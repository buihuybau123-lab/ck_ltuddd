package com.tdtu.bankingapp.presentation.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.tdtu.bankingapp.data.model.Account
import com.tdtu.bankingapp.data.model.Transaction
import com.tdtu.bankingapp.domain.repository.AccountRepository
import com.tdtu.bankingapp.util.PendingAction
import com.tdtu.bankingapp.util.PendingTransactionHolder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AccountDetailUiState(
    val account: Account? = null,
    val userAccounts: List<Account> = emptyList(),
    val selectedAccountScopeId: String = "ALL",
    val transactions: List<Transaction> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val successMessage: String? = null
)

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val auth: FirebaseAuth,
    private val accountRepository: AccountRepository,
    private val pendingHolder: PendingTransactionHolder
) : ViewModel() {

    private val _uiState = MutableStateFlow(AccountDetailUiState())
    val uiState: StateFlow<AccountDetailUiState> = _uiState.asStateFlow()

    private val _selectedScopeId = MutableStateFlow("ALL")
    private val _userAccounts = MutableStateFlow<List<Account>>(emptyList())

    fun loadAccount(accountId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            accountRepository.getAccountByIdFlow(accountId).collect { account ->
                if (account != null) {
                    _uiState.value = _uiState.value.copy(account = account, isLoading = false)
                } else {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = "Không tìm thấy thông tin tài khoản"
                    )
                }
            }
        }
        loadTransactions(accountId)
    }

    fun loadTransactions(accountId: String) {
        viewModelScope.launch {
            accountRepository.getTransactionHistoryFlow(accountId).collect { txList ->
                _uiState.value = _uiState.value.copy(transactions = txList, isLoading = false)
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun loadStatisticsContext(initialAccountId: String) {
        val normalized = if (initialAccountId.isBlank() || initialAccountId == "ALL") "ALL" else initialAccountId
        _selectedScopeId.value = normalized
        _uiState.value = _uiState.value.copy(
            selectedAccountScopeId = normalized,
            isLoading = true,
            error = null
        )

        val uid = auth.currentUser?.uid
        if (uid == null) {
            _uiState.value = _uiState.value.copy(isLoading = false)
            return
        }

        viewModelScope.launch {
            accountRepository.getAccountsByUserFlow(uid).collect { list ->
                _userAccounts.value = list
                val validScope = if (_selectedScopeId.value != "ALL" && list.none { it.accountId == _selectedScopeId.value }) {
                    "ALL"
                } else {
                    _selectedScopeId.value
                }
                _selectedScopeId.value = validScope
                _uiState.value = _uiState.value.copy(
                    userAccounts = list,
                    selectedAccountScopeId = validScope,
                    isLoading = if (list.isEmpty()) false else _uiState.value.isLoading
                )
            }
        }

        viewModelScope.launch {
            combine(_userAccounts, _selectedScopeId) { accounts, scopeId ->
                if (scopeId == "ALL") {
                    accounts.map { it.accountId }.distinct()
                } else {
                    listOf(scopeId)
                }
            }
                .distinctUntilChanged()
                .flatMapLatest { targetIds ->
                    if (targetIds.isEmpty()) {
                        flowOf(emptyList())
                    } else {
                        combine(
                            targetIds.map { id ->
                                accountRepository.getTransactionHistoryFlow(id)
                                    .onStart { emit(emptyList()) }
                            }
                        ) { arrays ->
                            arrays.asList()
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
                .collect { txs ->
                    _uiState.value = _uiState.value.copy(
                        transactions = txs,
                        isLoading = false
                    )
                }
        }
    }

    fun selectStatisticsScope(scopeId: String) {
        _selectedScopeId.value = scopeId
        _uiState.value = _uiState.value.copy(selectedAccountScopeId = scopeId)
    }

    fun queueDeposit(accountId: String, amount: Double, gateway: String) {
        pendingHolder.set(PendingAction.Deposit(accountId, amount, gateway))
    }

    fun queueWithdraw(accountId: String, amount: Double): Boolean {
        val current = _uiState.value.account?.balance ?: 0.0
        if (current < amount) {
            _uiState.value = _uiState.value.copy(error = "Số dư không đủ để rút")
            return false
        }
        pendingHolder.set(PendingAction.Withdraw(accountId, amount))
        return true
    }

    fun queueDeleteAccount(accountId: String, accountNumber: String) {
        pendingHolder.set(PendingAction.DeleteAccount(accountId, accountNumber))
    }

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(error = null, successMessage = null)
    }
}
