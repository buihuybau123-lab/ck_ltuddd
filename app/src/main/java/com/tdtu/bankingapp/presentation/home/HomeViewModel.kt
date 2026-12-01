package com.tdtu.bankingapp.presentation.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.tdtu.bankingapp.data.model.Account
import com.tdtu.bankingapp.data.model.AccountType
import com.tdtu.bankingapp.data.model.Transaction
import com.tdtu.bankingapp.data.model.TransactionStatus
import com.tdtu.bankingapp.data.model.TransactionType
import com.tdtu.bankingapp.data.model.User
import com.tdtu.bankingapp.data.model.UserRole
import com.tdtu.bankingapp.domain.repository.AccountRepository
import com.tdtu.bankingapp.domain.repository.AuthRepository
import com.tdtu.bankingapp.util.BankingNotificationHelper
import com.tdtu.bankingapp.util.PendingAction
import com.tdtu.bankingapp.util.PendingTransactionHolder
import com.tdtu.bankingapp.util.Result
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val authRepository: AuthRepository,
    private val accountRepository: AccountRepository,
    private val pendingHolder: PendingTransactionHolder
) : ViewModel() {

    private val _currentUser = MutableStateFlow<User?>(null)
    val currentUser: StateFlow<User?> = _currentUser.asStateFlow()

    private val _accounts = MutableStateFlow<List<Account>>(emptyList())
    val accounts: StateFlow<List<Account>> = _accounts.asStateFlow()

    private val _totalBalance = MutableStateFlow(0.0)
    val totalBalance: StateFlow<Double> = _totalBalance.asStateFlow()

    private val _transactions = MutableStateFlow<List<Transaction>>(emptyList())
    val transactions: StateFlow<List<Transaction>> = _transactions.asStateFlow()

    private val _selectedStatsAccountId = MutableStateFlow("ALL")
    val selectedStatsAccountId: StateFlow<String> = _selectedStatsAccountId.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private var hasCheckedInitialAccount = false

    init {
        loadUserData()
    }

    private fun loadUserData() {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        observeAllTransactions()
        viewModelScope.launch {
            authRepository.getCurrentUserFlow().collect { user ->
                _currentUser.value = user
            }
        }
        viewModelScope.launch {
            accountRepository.getAccountsByUserFlow(uid).collect { accounts ->
                _accounts.value = accounts
                _totalBalance.value = accounts.sumOf { it.balance }
                if (_selectedStatsAccountId.value != "ALL" &&
                    accounts.none { it.accountId == _selectedStatsAccountId.value }
                ) {
                    _selectedStatsAccountId.value = "ALL"
                }

                // Ensure every customer starts with at least 1 default Checking account on initial entry
                if (!hasCheckedInitialAccount) {
                    hasCheckedInitialAccount = true
                    if (accounts.isEmpty()) {
                        val userRes = authRepository.getUserById(uid)
                        val isCustomer = userRes is Result.Success && userRes.data.toRole() == UserRole.CUSTOMER
                        if (isCustomer) {
                            accountRepository.createAccount(
                                Account().apply {
                                    userId = uid
                                    type = AccountType.CHECKING.name
                                    balance = 5_000_000.0
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeAllTransactions() {
        viewModelScope.launch {
            _accounts
                .map { list -> list.map { it.accountId }.distinct() }
                .distinctUntilChanged()
                .flatMapLatest { accountIds ->
                    if (accountIds.isEmpty()) {
                        flowOf(emptyList())
                    } else {
                        combine(
                            accountIds.map { id ->
                                accountRepository.getTransactionHistoryFlow(id)
                                    .onStart { emit(emptyList()) }
                            }
                        ) { txArrays ->
                            txArrays
                                .asList()
                                .flatten()
                                .distinctBy { tx ->
                                    val id = tx.txId
                                    if (!id.isNullOrBlank()) id
                                    else "${tx.timestamp.seconds}_${tx.fromAccountId}_${tx.toAccountId}_${tx.amount}_${tx.type}"
                                }
                                .sortedByDescending { it.timestamp }
                        }
                    }
                }
                .collect { merged ->
                    _transactions.value = merged
                    val uid = FirebaseAuth.getInstance().currentUser?.uid
                    val ownedIds = _accounts.value.map { it.accountId }.toSet()
                    if (uid != null && ownedIds.isNotEmpty()) {
                        notifyNewIncomingTransactions(uid, ownedIds, merged)
                    }
                }
        }
    }

    private fun notifyNewIncomingTransactions(
        uid: String,
        ownedIds: Set<String>,
        transactions: List<Transaction>
    ) {
        val prefs = appContext.getSharedPreferences("tdtu_incoming_notif", Context.MODE_PRIVATE)
        val setKey = "notified_tx_$uid"
        val anchorKey = "anchor_ms_$uid"
        val now = System.currentTimeMillis()
        val storedAnchor = prefs.getLong(anchorKey, 0L)
        val lookbackFloorMs = if (storedAnchor == 0L) {
            now - 15 * 60_000L
        } else {
            minOf(storedAnchor, now) - 60_000L
        }

        val notified = (prefs.getStringSet(setKey, emptySet()) ?: emptySet()).toMutableSet()
        var latestNotifiedMs = storedAnchor
        var changed = false

        // Inspect oldest-to-newest so notification history ends with newest item on top
        val candidates = transactions
            .filter { it.toStatus() == TransactionStatus.SUCCESS }
            .sortedBy { it.timestamp.toDate().time }

        for (tx in candidates) {
            val isIncoming = tx.toAccountId in ownedIds && tx.fromAccountId !in ownedIds
            if (!isIncoming) continue

            val type = tx.toType()
            val isEligibleType = type == TransactionType.TRANSFER ||
                (type == TransactionType.DEPOSIT && !BankingNotificationHelper.isInSelfDepositWindow())
            if (!isEligibleType) continue

            val txTimeMs = tx.timestamp.toDate().time
            val txKey = tx.txId.ifBlank { "${tx.timestamp.seconds}_${tx.fromAccountId}_${tx.toAccountId}_${tx.amount}" }
            if (txTimeMs >= lookbackFloorMs && !notified.contains(txKey)) {
                BankingNotificationHelper.notifyIncomingMoney(appContext, tx)
                notified.add(txKey)
                changed = true
                if (txTimeMs > latestNotifiedMs) latestNotifiedMs = txTimeMs
            }
        }

        if (changed) {
            val trimmed = if (notified.size > 120) notified.toList().takeLast(100).toSet() else notified
            prefs.edit()
                .putStringSet(setKey, trimmed)
                .putLong(anchorKey, maxOf(latestNotifiedMs, now))
                .apply()
        } else if (storedAnchor == 0L) {
            prefs.edit().putLong(anchorKey, now).apply()
        }
    }

    fun setSelectedStatsAccountId(accountId: String) {
        _selectedStatsAccountId.value = accountId
    }

    fun queueCreateAccount(accountType: AccountType, initialBalance: Double) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        pendingHolder.set(
            PendingAction.CreateAccount(
                userId = uid,
                accountType = accountType,
                initialBalance = initialBalance
            )
        )
    }

    fun queueDeleteAccount(account: Account) {
        pendingHolder.set(PendingAction.DeleteAccount(account.accountId, account.accountNumber))
    }

    fun clearStatusMessage() { _statusMessage.value = null }

    fun logout() {
        viewModelScope.launch { authRepository.logout() }
    }
}
