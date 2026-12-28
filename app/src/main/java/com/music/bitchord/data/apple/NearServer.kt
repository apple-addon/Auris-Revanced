package com.music.bitchord.data.apple

import com.music.bitchord.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Which of our two servers answers this phone faster, asked before a plan on our own accounts is paid: the place is made
 * on that one. Unknown says nothing, and the server goes by the country.
 */
internal object NearServer {
    private const val MUMBAI = "https://music.alac.in/healthz"
    private const val FRANKFURT = "https://us.alac.in/healthz"

    private val quick by lazy { Http.client.newBuilder().callTimeout(1_500, TimeUnit.MILLISECONDS).build() }

    suspend fun name(): String? = coroutineScope {
        val mumbai = async { milliseconds(MUMBAI) }
        val frankfurt = async { milliseconds(FRANKFURT) }
        nearer(mumbai.await(), frankfurt.await())
    }

    /** The better of two answers: the first one also opens the line. */
    private suspend fun milliseconds(url: String): Long? = withContext(Dispatchers.IO) {
        List(2) {
            runCatching {
                val began = System.nanoTime()
                quick.newCall(Request.Builder().url(url).build()).execute().use { answer ->
                    if (answer.isSuccessful) (System.nanoTime() - began) / 1_000_000 else null
                }
            }.getOrNull()
        }.filterNotNull().minOrNull()
    }
}

/** Only when both have answered: a server that is away for a moment is not a far one. */
internal fun nearer(mumbai: Long?, frankfurt: Long?): String? = when {
    mumbai == null || frankfurt == null -> null
    frankfurt < mumbai -> "us"
    else -> "in"
}
