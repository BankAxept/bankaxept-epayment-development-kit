package no.bankaxept.epayment.client.base.internal;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Flow;
import no.bankaxept.epayment.client.base.accesstoken.AccessTokenSubscriber;

public final class AccessTokens {

  private AccessTokens() {}

  public static CompletableFuture<String> current(Flow.Publisher<String> publisher) {
    return new AccessTokenSubscriber(publisher).future();
  }

}
