package com.music.bitchord

import android.app.Application
import coil3.asImage
import coil3.annotation.ExperimentalCoilApi
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.request.SuccessResult
import coil3.size.Size
import coil3.target.Target
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CoverRetryTest {
    private val request = ImageRequest.Builder(RuntimeEnvironment.getApplication()).data("https://a/b.jpg").target(object : Target {}).build()

    private class Chain(override val request: ImageRequest, val answer: () -> Boolean) : Interceptor.Chain {
        override val size: Size = Size.ORIGINAL
        override fun withRequest(request: ImageRequest) = Chain(request, answer)
        override fun withSize(size: Size) = this
        override suspend fun proceed(): ImageResult =
            if (answer()) SuccessResult(android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).asImage(), request) else ErrorResult(null, request, IOException("no network"))
    }

    @Test
    fun `a cover comes with the network however long it was away`() = runBlocking {
        val back = CompletableDeferred<Unit>()
        val retry = CoverRetry(waits = listOf(10L, 10L), networkChange = { back.await() })
        val picture = async { retry.intercept(Chain(request) { back.isCompleted }) }
        delay(300)
        assertFalse("it waits, it does not give up", picture.isCompleted)
        back.complete(Unit)
        assertTrue(picture.await() is SuccessResult)
    }
}
