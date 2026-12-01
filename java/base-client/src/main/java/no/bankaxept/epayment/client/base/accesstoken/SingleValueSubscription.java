package no.bankaxept.epayment.client.base.accesstoken;

import java.util.concurrent.Flow;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * Emits a single value on first demand and then completes, as required by the {@link Flow} specification.
 */
final class SingleValueSubscription<T> implements Flow.Subscription {

  private final Flow.Subscriber<? super T> subscriber;
  private final Supplier<T> value;
  private final AtomicBoolean done = new AtomicBoolean();

  private SingleValueSubscription(Flow.Subscriber<? super T> subscriber, Supplier<T> value) {
    this.subscriber = subscriber;
    this.value = value;
  }

  static <T> void emit(Flow.Subscriber<? super T> subscriber, Supplier<T> value) {
    subscriber.onSubscribe(new SingleValueSubscription<>(subscriber, value));
  }

  @Override
  public void request(long n) {
    if (n <= 0) {
      if (done.compareAndSet(false, true)) {
        subscriber.onError(new IllegalArgumentException("Non-positive request: " + n));
      }
      return;
    }
    if (!done.compareAndSet(false, true)) {
      return;
    }
    T item;
    try {
      item = value.get();
    } catch (RuntimeException e) {
      subscriber.onError(e);
      return;
    }
    subscriber.onNext(item);
    subscriber.onComplete();
  }

  @Override
  public void cancel() {
    done.set(true);
  }
}
