package eu.kanade.tachiyomi.network

import eu.kanade.tachiyomi.runtime.TachiyomiRuntime
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import rx.Observable
import rx.Producer
import rx.Subscription

val jsonMime = "application/json; charset=utf-8".toMediaType()

@Deprecated("Use suspend APIs instead")
fun Call.asObservable(): Observable<Response> {
    return Observable.unsafeCreate { subscriber ->
        val call = clone()
        val requestArbiter =
            object : Producer, Subscription {
                val started = AtomicBoolean(false)

                override fun request(n: Long) {
                    if (n == 0L || !started.compareAndSet(false, true)) return
                    try {
                        val response = call.execute()
                        if (!subscriber.isUnsubscribed) {
                            subscriber.onNext(response)
                            subscriber.onCompleted()
                        }
                    } catch (e: Exception) {
                        if (!subscriber.isUnsubscribed) subscriber.onError(e)
                    }
                }

                override fun unsubscribe() {
                    call.cancel()
                }

                override fun isUnsubscribed(): Boolean = call.isCanceled()
            }
        subscriber.add(requestArbiter)
        subscriber.setProducer(requestArbiter)
    }
}

@Deprecated("Use suspend APIs instead")
fun Call.asObservableSuccess(): Observable<Response> {
    @Suppress("DEPRECATION")
    return asObservable().doOnNext { response ->
        if (!response.isSuccessful) {
            response.close()
            throw HttpException(response.code)
        }
    }
}

private suspend fun Call.awaitCall(callStack: Array<StackTraceElement>): Response =
    suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation {
            runCatching { cancel() }
        }
        enqueue(
            object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isCancelled) return
                    continuation.resumeWithException(
                        IOException(e.message, e).apply { stackTrace = callStack },
                    )
                }

                override fun onResponse(call: Call, response: Response) {
                    if (continuation.isCancelled) {
                        response.close()
                    } else {
                        continuation.resume(response)
                    }
                }
            },
        )
    }

suspend fun Call.await(): Response =
    awaitCall(Exception().stackTrace.let { it.copyOfRange(1, it.size) })

suspend fun Call.awaitSuccess(): Response {
    val callStack = Exception().stackTrace.let { it.copyOfRange(1, it.size) }
    val response = awaitCall(callStack)
    if (!response.isSuccessful) {
        response.close()
        throw HttpException(response.code).apply { stackTrace = callStack }
    }
    return response
}

fun OkHttpClient.newCachelessCallWithProgress(
    request: Request,
    listener: ProgressListener,
): Call {
    val progressClient = newBuilder()
        .cache(null)
        .addNetworkInterceptor { chain ->
            val originalResponse = chain.proceed(chain.request())
            val body = originalResponse.body
            if (body == null) {
                originalResponse
            } else {
                originalResponse.newBuilder()
                    .body(ProgressResponseBody(body, listener))
                    .build()
            }
        }
        .build()
    return progressClient.newCall(request)
}

inline fun <reified T> Response.parseAs(): T =
    decodeFromJsonResponse(serializer(), this, TachiyomiRuntime.json)

fun <T> decodeFromJsonResponse(
    deserializer: DeserializationStrategy<T>,
    response: Response,
    json: Json = TachiyomiRuntime.json,
): T {
    val text = response.body?.string().orEmpty()
    return json.decodeFromString(deserializer, text)
}
