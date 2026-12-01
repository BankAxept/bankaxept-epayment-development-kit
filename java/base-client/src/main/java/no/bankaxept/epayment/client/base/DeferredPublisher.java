package no.bankaxept.epayment.client.base;

import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Publishes the result of a request that can only be built once an asynchronously obtained value (an access token) is
 * available. The value is obtained per subscription, so the calling thread is never blocked while waiting for it.
 */
final class DeferredPublisher<V, T> implements Flow.Publisher<T> {

  private final Supplier<? extends CompletionStage<V>> valueSupplier;
  private final Function<V, Flow.Publisher<T>> publisherFactory;

  DeferredPublisher(
      Supplier<? extends CompletionStage<V>> valueSupplier,
      Function<V, Flow.Publisher<T>> publisherFactory
  ) {
    this.valueSupplier = valueSupplier;
    this.publisherFactory = publisherFactory;
  }

  @Override
  public void subscribe(Flow.Subscriber<? super T> subscriber) {
    var subscription = new ForwardingSubscription();
    subscriber.onSubscribe(subscription);
    CompletionStage<V> value;
    try {
      value = valueSupplier.get();
    } catch (RuntimeException e) {
      subscription.terminate(() -> subscriber.onError(e));
      return;
    }
    value.whenComplete((resolved, error) -> {
      if (error != null) {
        Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
        subscription.terminate(() -> subscriber.onError(cause));
        return;
      }
      Flow.Publisher<T> delegate;
      try {
        delegate = publisherFactory.apply(resolved);
      } catch (RuntimeException e) {
        subscription.terminate(() -> subscriber.onError(e));
        return;
      }
      if (subscription.isCancelled()) {
        return;
      }
      delegate.subscribe(new Flow.Subscriber<T>() {
        @Override
        public void onSubscribe(Flow.Subscription delegateSubscription) {
          subscription.attach(delegateSubscription);
        }

        @Override
        public void onNext(T item) {
          subscriber.onNext(item);
        }

        @Override
        public void onError(Throwable throwable) {
          subscriber.onError(throwable);
        }

        @Override
        public void onComplete() {
          subscriber.onComplete();
        }
      });
    });
  }

  private static final class ForwardingSubscription implements Flow.Subscription {

    private Flow.Subscription delegate;
    private long pendingDemand;
    private boolean cancelled;

    @Override
    public void request(long n) {
      Flow.Subscription target;
      synchronized (this) {
        if (cancelled) {
          return;
        }
        if (delegate == null) {
          pendingDemand = n <= 0 || Long.MAX_VALUE - pendingDemand < n ? Long.MAX_VALUE : pendingDemand + n;
          return;
        }
        target = delegate;
      }
      target.request(n);
    }

    @Override
    public void cancel() {
      Flow.Subscription target;
      synchronized (this) {
        cancelled = true;
        target = delegate;
      }
      if (target != null) {
        target.cancel();
      }
    }

    synchronized boolean isCancelled() {
      return cancelled;
    }

    void attach(Flow.Subscription subscription) {
      long demand;
      boolean accepted;
      synchronized (this) {
        accepted = !cancelled;
        if (accepted) {
          delegate = subscription;
        }
        demand = pendingDemand;
        pendingDemand = 0;
      }
      if (!accepted) {
        subscription.cancel();
      } else if (demand > 0) {
        subscription.request(demand);
      }
    }

    void terminate(Runnable signal) {
      if (!isCancelled()) {
        signal.run();
      }
    }
  }
}
