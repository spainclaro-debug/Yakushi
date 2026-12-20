package suwayomi.tachidesk.manga.impl.util.lang

import kotlinx.coroutines.suspendCancellableCoroutine
import rx.Observable
import rx.Subscriber
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Suspend bridge for legacy RxJava-1 extension APIs. */
suspend fun <T> Observable<T>.awaitSingle(): T =
    suspendCancellableCoroutine { continuation ->
        val subscription = subscribe(
            object : Subscriber<T>() {
                override fun onCompleted() = Unit

                override fun onError(e: Throwable) {
                    if (!continuation.isCancelled) continuation.resumeWithException(e)
                }

                override fun onNext(value: T) {
                    if (!continuation.isCancelled) {
                        unsubscribe()
                        continuation.resume(value)
                    }
                }
            },
        )
        continuation.invokeOnCancellation { runCatching { subscription.unsubscribe() } }
    }
