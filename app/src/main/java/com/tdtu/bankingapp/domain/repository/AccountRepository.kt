package com.tdtu.bankingapp.domain.repository

import com.tdtu.bankingapp.data.model.Account
import com.tdtu.bankingapp.data.model.Beneficiary
import com.tdtu.bankingapp.data.model.Bill
import com.tdtu.bankingapp.data.model.Transaction
import com.tdtu.bankingapp.util.Result
import kotlinx.coroutines.flow.Flow

interface AccountRepository {
    suspend fun getAccountsByUser(userId: String): Result<List<Account>>
    fun getAccountsByUserFlow(userId: String): Flow<List<Account>>
    suspend fun getAccountById(accountId: String): Result<Account>
    fun getAccountByIdFlow(accountId: String): Flow<Account?>
    suspend fun getAccountByNumber(accountNumber: String): Result<Account?>
    suspend fun lookupRecipientByAccountNumber(accountNumber: String): Result<Pair<Account, String>?>
    suspend fun getAllAccounts(): Result<List<Account>>
    suspend fun getAllSavingAccounts(): Result<List<Account>>
    suspend fun getAllTransactions(): Result<List<Transaction>>
    suspend fun createAccount(account: Account): Result<Account>
    suspend fun updateAccount(account: Account): Result<Unit>
    suspend fun closeAccount(accountId: String, otp: String = "OFFICER_CUSTOMER_2FA"): Result<Unit>
    suspend fun creditSavingInterest(accountId: String, otp: String = "OFFICER_INTEREST_CREDIT"): Result<Double>
    suspend fun payMortgageInstallment(
        mortgageAccountId: String,
        sourceCheckingId: String,
        fullPayoff: Boolean,
        otp: String = ""
    ): Result<Transaction>
    suspend fun getTodayOutgoingTransferTotal(accountId: String): Double
    suspend fun deposit(accountId: String, amount: Double, otp: String = "", description: String = "Nạp tiền vào tài khoản"): Result<Unit>
    suspend fun withdraw(accountId: String, amount: Double, otp: String = "", description: String = "Rút tiền từ tài khoản"): Result<Unit>
    suspend fun payBill(accountId: String, bill: Bill, otp: String = ""): Result<Transaction>
    fun getPaidBillsByUserFlow(userId: String): Flow<List<Bill>>
    suspend fun getTransactionHistory(accountId: String): Result<List<Transaction>>
    fun getTransactionHistoryFlow(accountId: String): Flow<List<Transaction>>
    suspend fun performTransfer(transaction: Transaction): Result<Transaction>
    suspend fun saveBeneficiary(ownerUserId: String, accountNumber: String, recipientName: String, bankName: String): Result<Unit>
    fun getBeneficiariesFlow(ownerUserId: String): Flow<List<Beneficiary>>
    suspend fun deleteBeneficiary(id: String): Result<Unit>
}
