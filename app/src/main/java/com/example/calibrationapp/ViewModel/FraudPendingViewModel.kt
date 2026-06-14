package com.example.calibrationapp.UI

import androidx.lifecycle.ViewModel
import androidx.lifecycle.SavedStateHandle

class FraudPendingViewModel(private val state: SavedStateHandle) : ViewModel() {
    companion object {
        private const val KEY_PENDING = "fraud_pending"
    }

    fun isPending(): Boolean = state.get(KEY_PENDING) ?: false

    fun setPending(pending: Boolean) {
        state.set(KEY_PENDING, pending)
    }

    fun clearPending() {
        state.set(KEY_PENDING, false)
    }
}