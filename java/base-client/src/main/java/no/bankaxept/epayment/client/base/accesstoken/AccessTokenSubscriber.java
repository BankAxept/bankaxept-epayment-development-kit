package no.bankaxept.epayment.client.base.accesstoken;

import java.time.Duration;
import java.util.NoSuchElementException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import no.bankaxept.epayment.client.base.AccessFailed;

public class AccessTokenSubscriber implements Flow.Subscriber<String> {

  private final CompletableFuture<String> token = new CompletableFuture<>();

  public AccessTokenSubscriber(Flow.Publisher<String> tokenProcessor) {
    tokenProcessor.subscribe(this);
  }

  @Override
  public void onSubscribe(Flow.Subscription subscription) {
    token.whenComplete((value, error) -> {
      if (error != null) {
        subscription.cancel();
      }
    });
    subscription.request(1);
  }

  @Override
  public void onNext(String item) {
    if (item == null) {
      token.completeExceptionally(new NoSuchElementException("Token publisher provided no token"));
    } else {
      token.complete(item);
    }
  }

  @Override
  public void onError(Throwable throwable) {
    token.completeExceptionally(throwable);
  }

  @Override
  public void onComplete() {
    token.completeExceptionally(new NoSuchElementException("Token publisher completed without a token"));
  }

  public CompletableFuture<String> future() {
    return token;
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

}
