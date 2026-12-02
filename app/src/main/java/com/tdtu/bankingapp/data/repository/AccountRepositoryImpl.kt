package com.tdtu.bankingapp.data.repository

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.QuerySnapshot
import com.tdtu.bankingapp.data.model.Account
import com.tdtu.bankingapp.data.model.AccountType
import com.tdtu.bankingapp.data.model.Beneficiary
import com.tdtu.bankingapp.data.model.Bill
import com.tdtu.bankingapp.data.model.Transaction
import com.tdtu.bankingapp.data.model.TransactionStatus
import com.tdtu.bankingapp.data.model.TransactionType
import com.tdtu.bankingapp.domain.repository.AccountRepository
import com.tdtu.bankingapp.util.Result
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AccountRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : AccountRepository {

    private val accountsCol = firestore.collection("accounts")
    private val transactionsCol = firestore.collection("transactions")
    private val billsCol = firestore.collection("bills")
    private val usersCol = firestore.collection("users")
    private val beneficiariesCol = firestore.collection("beneficiaries")

    override suspend fun getAccountsByUser(userId: String): Result<List<Account>> {
        return try {
            val snap = accountsCol.whereEqualTo("userId", userId).get().await()
            val list = snap.toObjects(Account::class.java)
                .filter { it.isActive && it.userId.isNotBlank() && it.accountNumber.isNotBlank() }
            Result.Success(list)
        } catch (e: Exception) { Result.Error(e) }
    }

    override fun getAccountsByUserFlow(userId: String): Flow<List<Account>> = callbackFlow {
        val listener = accountsCol.whereEqualTo("userId", userId)
            .addSnapshotListener { snap, _ ->
                val list = snap?.toObjects(Account::class.java)
                    ?.filter { it.isActive && it.userId.isNotBlank() && it.accountNumber.isNotBlank() }
                    ?: emptyList()
                trySend(list)
            }
        awaitClose { listener.remove() }
    }

    override suspend fun getAccountById(accountId: String): Result<Account> {
        return try {
            val doc = accountsCol.document(accountId).get().await()
            val account = doc.toObject(Account::class.java)
            if (account != null) Result.Success(account)
            else Result.Error(Exception("Account not found"))
        } catch (e: Exception) { Result.Error(e) }
    }

    override fun getAccountByIdFlow(accountId: String): Flow<Account?> = callbackFlow {
        val listener = accountsCol.document(accountId)
            .addSnapshotListener { snap, _ ->
                trySend(snap?.toObject(Account::class.java))
            }
        awaitClose { listener.remove() }
    }

    override suspend fun getAccountByNumber(accountNumber: String): Result<Account?> {
        return try {
            val clean = accountNumber.trim().replace(" ", "")
            val snap = accountsCol.whereEqualTo("accountNumber", clean)
                .limit(1).get().await()
            Result.Success(snap.toObjects(Account::class.java).firstOrNull())
        } catch (e: Exception) { Result.Error(e) }
    }

    override suspend fun lookupRecipientByAccountNumber(accountNumber: String): Result<Pair<Account, String>?> {
        return try {
            val clean = accountNumber.trim().replace(" ", "")
            if (clean.length < 6) return Result.Success(null)
            val snap = accountsCol.whereEqualTo("accountNumber", clean)
                .limit(1).get().await()
            val account = snap.toObjects(Account::class.java).firstOrNull()
                ?: return Result.Success(null)
            val userDoc = usersCol.document(account.userId).get().await()
            val fullName = userDoc.getString("fullName") ?: "Khách hàng TDTU Bank"
            Result.Success(Pair(account, fullName))
        } catch (e: Exception) { Result.Error(e) }
    }

    override suspend fun createAccount(account: Account): Result<Account> {
        return try {
            val id = UUID.randomUUID().toString()
            val number = generateAccountNumber()
            val newAccount = Account(account).apply {
                accountId = id
                accountNumber = number
            }
            accountsCol.document(id).set(newAccount).await()
            Result.Success(newAccount)
        } catch (e: Exception) { Result.Error(e) }
    }

    override suspend fun getAllAccounts(): Result<List<Account>> {
        return try {
            val snap = accountsCol.get().await()
            val list = snap.toObjects(Account::class.java)
                .filter { it.isActive && it.userId.isNotBlank() && it.accountNumber.isNotBlank() }
            Result.Success(list)
        } catch (e: Exception) { Result.Error(e) }
    }

    override suspend fun getAllSavingAccounts(): Result<List<Account>> {
        return try {
            val snap = accountsCol.whereEqualTo("type", AccountType.SAVING.name).get().await()
            Result.Success(
                snap.toObjects(Account::class.java)
                    .filter { it.isActive && it.userId.isNotBlank() && it.accountNumber.isNotBlank() }
            )
        } catch (e: Exception) { Result.Error(e) }
    }

    override suspend fun getAllTransactions(): Result<List<Transaction>> {
        return try {
            val snap = transactionsCol.get().await()
            val list = snap.toObjects(Transaction::class.java)
                .sortedByDescending { it.timestamp }
            Result.Success(list)
        } catch (e: Exception) { Result.Error(e) }
    }

    override suspend fun updateAccount(account: Account): Result<Unit> {
        return try {
            accountsCol.document(account.accountId).set(account).await()
            Result.Success(Unit)
        } catch (e: Exception) { Result.Error(e) }
    }

    override suspend fun deleteAccount(accountId: String): Result<Unit> {
        return try {
            accountsCol.document(accountId).delete().await()
            Result.Success(Unit)
        } catch (e: Exception) { Result.Error(e) }
    }

    override suspend fun deposit(accountId: String, amount: Double, otp: String, description: String): Result<Unit> {
        return try {
            val txId = UUID.randomUUID().toString()
            firestore.runTransaction { tx ->
                val ref = accountsCol.document(accountId)
                val snap = tx.get(ref)
                val current = snap.getDouble("balance") ?: 0.0
                val accNumber = snap.getString("accountNumber") ?: ""
                tx.update(ref, "balance", current + amount)

                val record = Transaction().apply {
                    this.txId = txId
                    fromAccountId = ""
                    toAccountId = accountId
                    toAccountNumber = accNumber
                    this.amount = amount
                    type = TransactionType.DEPOSIT.name
                    status = TransactionStatus.SUCCESS.name
                    this.description = description
                    this.otp = otp
                    timestamp = Timestamp.now()
                }
                tx.set(transactionsCol.document(txId), record)
            }.await()
            Result.Success(Unit)
        } catch (e: Exception) { Result.Error(e) }
    }

    override suspend fun withdraw(accountId: String, amount: Double, otp: String, description: String): Result<Unit> {
        return try {
            val txId = UUID.randomUUID().toString()
            firestore.runTransaction { tx ->
                val ref = accountsCol.document(accountId)
                val snap = tx.get(ref)
                val current = snap.getDouble("balance") ?: 0.0
                if (current < amount) throw Exception("Số dư không đủ")
                tx.update(ref, "balance", current - amount)

                val record = Transaction().apply {
                    this.txId = txId
                    fromAccountId = accountId
                    toAccountId = ""
                    this.amount = amount
                    type = TransactionType.WITHDRAWAL.name
                    status = TransactionStatus.SUCCESS.name
                    this.description = description
                    this.otp = otp
                    timestamp = Timestamp.now()
                }
                tx.set(transactionsCol.document(txId), record)
            }.await()
            Result.Success(Unit)
        } catch (e: Exception) { Result.Error(e) }
    }

    override suspend fun payBill(accountId: String, bill: Bill, otp: String): Result<Transaction> {
        return try {
            val txId = UUID.randomUUID().toString()
            val billId = bill.billId.ifEmpty { UUID.randomUUID().toString() }
            val txType = if (bill.type == "PHONE_TOPUP") TransactionType.PHONE_TOPUP else TransactionType.BILL_PAYMENT
            val desc = buildString {
                append("Thanh toán ${bill.provider}")
                if (bill.accountCode.isNotBlank()) append(" (${bill.accountCode})")
                if (bill.details.isNotBlank()) append(" - ${bill.details}")
            }
            val record = Transaction().apply {
                this.txId = txId
                fromAccountId = accountId
                toAccountId = ""
                toAccountNumber = bill.accountCode
                toBankName = bill.provider
                amount = bill.amount
                type = txType.name
                status = TransactionStatus.SUCCESS.name
                description = desc
                this.otp = otp
                timestamp = Timestamp.now()
            }
            val paidBill = Bill(bill).apply {
                this.billId = billId
                isPaid = true
                paidAt = Timestamp.now()
            }

            firestore.runTransaction { tx ->
                val ref = accountsCol.document(accountId)
                val snap = tx.get(ref)
                val current = snap.getDouble("balance") ?: 0.0
                if (current < bill.amount) throw Exception("Số dư không đủ để thanh toán hóa đơn")
                tx.update(ref, "balance", current - bill.amount)
                tx.set(billsCol.document(billId), paidBill)
                tx.set(transactionsCol.document(txId), record)
            }.await()
            Result.Success(record)
        } catch (e: Exception) { Result.Error(e) }
    }

    override fun getPaidBillsByUserFlow(userId: String): Flow<List<Bill>> = callbackFlow {
        val listener = billsCol.whereEqualTo("userId", userId)
            .addSnapshotListener { snap, _ ->
                val list = (snap?.toObjects(Bill::class.java) ?: emptyList())
                    .filter { it.isPaid }
                    .sortedByDescending { it.paidAt }
                trySend(list)
            }
        awaitClose { listener.remove() }
    }

    private fun QuerySnapshot?.toTransactionsSafe(): List<Transaction> {
        if (this == null) return emptyList()
        return documents.mapNotNull { doc ->
            try {
                doc.toObject(Transaction::class.java)?.apply {
                    if (txId.isNullOrBlank()) txId = doc.id
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun Transaction.dedupKey(): String {
        val id = txId
        return if (!id.isNullOrBlank()) id
        else "${timestamp.seconds}_${fromAccountId}_${toAccountId}_${amount}_${type}"
    }

    override suspend fun getTransactionHistory(accountId: String): Result<List<Transaction>> {
        return try {
            val sent = transactionsCol.whereEqualTo("fromAccountId", accountId).get().await()
            val received = transactionsCol.whereEqualTo("toAccountId", accountId).get().await()
            val all = (sent.toTransactionsSafe() + received.toTransactionsSafe())
                .distinctBy { it.dedupKey() }
                .sortedByDescending { it.timestamp }
            Result.Success(all)
        } catch (e: Exception) { Result.Error(e) }
    }

    override fun getTransactionHistoryFlow(accountId: String): Flow<List<Transaction>> = callbackFlow {
        var sentList = emptyList<Transaction>()
        var receivedList = emptyList<Transaction>()

        fun emitMerged() {
            val merged = (sentList + receivedList)
                .distinctBy { it.dedupKey() }
                .sortedByDescending { it.timestamp }
            trySend(merged)
        }

        val sentListener = transactionsCol
            .whereEqualTo("fromAccountId", accountId)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    sentList = snap.toTransactionsSafe()
                    emitMerged()
                }
            }
        val receivedListener = transactionsCol
            .whereEqualTo("toAccountId", accountId)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    receivedList = snap.toTransactionsSafe()
                    emitMerged()
                }
            }
        awaitClose {
            sentListener.remove()
            receivedListener.remove()
        }
    }

    override suspend fun performTransfer(transaction: Transaction): Result<Transaction> {
        return try {
            val id = UUID.randomUUID().toString()
            val tx = Transaction(transaction).apply {
                txId = id
                status = TransactionStatus.SUCCESS.name
                timestamp = Timestamp.now()
            }

            firestore.runTransaction { firestoreTx ->
                // Firestore requires ALL reads before ANY writes
                val fromRef = accountsCol.document(transaction.fromAccountId)
                val fromSnap = firestoreTx.get(fromRef)

                val toRef = if (transaction.toAccountId.isNotEmpty()) {
                    accountsCol.document(transaction.toAccountId)
                } else null
                val toSnap = toRef?.let { firestoreTx.get(it) }

                val fromBalance = fromSnap.getDouble("balance") ?: 0.0
                val totalDebit = transaction.amount + transaction.fee
                if (fromBalance < totalDebit) {
                    throw Exception("Số dư không đủ để thực hiện giao dịch")
                }

                // Now perform all writes
                firestoreTx.update(fromRef, "balance", fromBalance - totalDebit)
                if (toRef != null && toSnap != null && toSnap.exists()) {
                    val toBalance = toSnap.getDouble("balance") ?: 0.0
                    firestoreTx.update(toRef, "balance", toBalance + transaction.amount)
                }
                firestoreTx.set(transactionsCol.document(id), tx)
            }.await()

            Result.Success(tx)
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun saveBeneficiary(
        ownerUserId: String,
        accountNumber: String,
        recipientName: String,
        bankName: String
    ): Result<Unit> {
        return try {
            val cleanAcc = accountNumber.trim().replace(" ", "")
            if (ownerUserId.isBlank() || cleanAcc.isBlank()) return Result.Success(Unit)
            val docId = "${ownerUserId}_${bankName.replace(" ", "")}_$cleanAcc"
            val item = Beneficiary(
                docId,
                ownerUserId,
                cleanAcc,
                recipientName.ifBlank { cleanAcc },
                bankName,
                Timestamp.now()
            )
            beneficiariesCol.document(docId).set(item).await()
            Result.Success(Unit)
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override fun getBeneficiariesFlow(ownerUserId: String): Flow<List<Beneficiary>> = callbackFlow {
        val listener = beneficiariesCol.whereEqualTo("ownerUserId", ownerUserId)
            .addSnapshotListener { snap, _ ->
                val list = (snap?.toObjects(Beneficiary::class.java) ?: emptyList())
                    .sortedByDescending { it.updatedAt }
                trySend(list)
            }
        awaitClose { listener.remove() }
    }

    override suspend fun deleteBeneficiary(id: String): Result<Unit> {
        return try {
            beneficiariesCol.document(id).delete().await()
            Result.Success(Unit)
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    private fun generateAccountNumber(): String {
        val prefix = "0968"
        val suffix = (100000000..999999999).random()
        return "$prefix$suffix"
    }
}
