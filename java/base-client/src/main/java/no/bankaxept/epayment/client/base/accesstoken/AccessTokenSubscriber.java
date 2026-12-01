package no.bankaxept.epayment.client.base.accesstoken;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import no.bankaxept.epayment.client.base.AccessFailed;

public class AccessTokenSubscriber implements Flow.Subscriber<String> {

  private final CompletableFuture<String> token = new CompletableFuture<>();
  private Flow.Subscription subscription;

  public AccessTokenSubscriber(AccessTokenPublisher tokenPublisher) {
    this((Flow.Publisher<String>) tokenPublisher);
  }

  public AccessTokenSubscriber(Flow.Publisher<String> tokenPublisher) {
    tokenPublisher.subscribe(this);
  }

  @Override
  public void onSubscribe(Flow.Subscription subscription) {
    this.subscription = subscription;
    subscription.request(1);
  }

  @Override
  public void onNext(String item) {
    if (token.complete(item) && subscription != null) {
      subscription.cancel();
    }
  }

  @Override
  public void onError(Throwable throwable) {
    token.completeExceptionally(throwable);
  }

  @Override
  public void onComplete() {
    token.completeExceptionally(new IllegalStateException("Access token publisher completed without a token"));
  }

  public String get(Duration timeout) {
    try {
      return token.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
    } catch (ExecutionException e) {
      throw new AccessFailed(e.getCause());
    } catch (Exception e) {
      throw new AccessFailed(e);
    }
  }

  /**
   * Non-blocking variant of {@link #get(Duration)}. Completes exceptionally with {@link AccessFailed} if no token is
   * published within the timeout or the publisher fails.
   */
  public CompletableFuture<String> toFuture(Duration timeout) {
    return token
        .orTimeout(timeout.toMillis(), TimeUnit.MILLISECONDS)
        .handle((value, error) -> {
          if (error == null) {
            return value;
          }
          Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
          throw cause instanceof AccessFailed accessFailed ? accessFailed : new AccessFailed(cause);
        });
  }
}
