package com.smarcalc.not

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.smarcalc.not.util.Notifier
import com.smarcalc.not.util.Trivia
import kotlin.random.Random

class TriviaWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {

    override fun doWork(): Result {
        return try {
            Notifier.ensureChannel(applicationContext)
            val fetched = Trivia.fetchSync()
            val pool = fetched.ifEmpty { Trivia.BUILTIN }
            val fact = pool[Random.nextInt(pool.size)]
            Notifier.postTrivia(applicationContext, fact)
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
