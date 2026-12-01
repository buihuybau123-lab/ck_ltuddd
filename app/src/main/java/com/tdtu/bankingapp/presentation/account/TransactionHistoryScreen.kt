package com.tdtu.bankingapp.presentation.account

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.hilt.navigation.compose.hiltViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionHistoryScreen(
    accountId: String,
    onBack: () -> Unit,
    viewModel: AccountViewModel = hiltViewModel()
) {
    LaunchedEffect(accountId) { viewModel.loadAccount(accountId) }
    // Delegated to the separate TransactionHistoryScreen in transaction package
}
