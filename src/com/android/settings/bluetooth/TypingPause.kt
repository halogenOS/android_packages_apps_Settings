/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.bluetooth

import com.android.settings.accessibility.shared.utils.debounce
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.job

/** Product choice: the pause in typing after which a box sends the value typed in it. */
private val TYPING_PAUSE = 1.seconds

internal class TypingPause(scope: CoroutineScope) {
    private val pendingActions =
        CoroutineScope(scope.coroutineContext + Job(scope.coroutineContext.job))

    private var action: () -> Unit = {}

    private val runActionAfterPause = debounce(TYPING_PAUSE, pendingActions) { action() }

    fun restart(action: () -> Unit) {
        this.action = action
        runActionAfterPause()
    }

    fun cancel() = pendingActions.coroutineContext.cancelChildren()
}
