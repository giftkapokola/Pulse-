package com.giftkapokola.pulsemusic

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable

/**
 * One place that creates every bottom sheet state in the app. The sheet opens fully expanded and
 * Back closes it in one step (no half-open stop).
 *
 * rememberModalBottomSheetState is marked deprecated in Material 3 1.5, but it is the only call
 * found so far that keeps this exact behaviour. When a replacement with the same behaviour is
 * confirmed, change it here and all 5 sheets follow.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Suppress("DEPRECATION")
@Composable
fun rememberExpandedSheetState() = rememberModalBottomSheetState(skipPartiallyExpanded = true)
