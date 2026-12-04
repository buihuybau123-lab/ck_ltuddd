package com.tdtu.bankingapp.util

import com.tdtu.bankingapp.data.model.Bill
import com.tdtu.bankingapp.data.model.Transaction
import javax.inject.Inject
import javax.inject.Singleton

sealed class PendingAction {
    data class Transfer(val transaction: Transaction) : PendingAction()
    data class Deposit(val accountId: String, val amount: Double, val method: String = "VNPay") : PendingAction()
    data class Withdraw(val accountId: String, val amount: Double) : PendingAction()
    data class BillPayment(val accountId: String, val bill: Bill) : PendingAction()
    data class PayMortgage(
        val mortgageAccountId: String,
        val mortgageAccountNumber: String,
        val sourceCheckingId: String,
        val fullPayoff: Boolean,
        val amount: Double,
        val description: String
    ) : PendingAction()
}

@Singleton
class PendingTransactionHolder @Inject constructor() {
    private var currentAction: PendingAction? = null

    fun set(action: PendingAction) {
        currentAction = action
    }

    fun get(): PendingAction? = currentAction

    fun clear() {
        currentAction = null
    }
}
