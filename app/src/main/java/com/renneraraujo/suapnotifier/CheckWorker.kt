package com.renneraraujo.suapnotifier

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/**
 * Verificação automática em segundo plano (a cada 15 min). A lógica fica em [Checker],
 * compartilhada com a verificação manual da tela.
 */
class CheckWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result =
        when (Checker.check(applicationContext)) {
            Checker.Outcome.TRANSIENT -> Result.retry()
            else -> Result.success()
        }
}
