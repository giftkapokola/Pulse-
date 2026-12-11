package com.giftkapokola.pulsemusic

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect

/**
 * Bottom sheet state that opens fully expanded (the old skipPartiallyExpanded = true behaviour),
 * so every option is visible without scrolling the sheet up.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberExpandedSheetState() =
    rememberBottomSheetState(SheetValue.Hidden).also { state ->
        LaunchedEffect(state) { state.expand() }
    }
