package no.bankaxept.epayment.client.base.accesstoken;


import java.util.concurrent.Flow;
import java.util.function.Supplier;

public class SuppliedAccessTokenPublisher implements AccessTokenPublisher {

  private final Supplier<String> tokenSupplier;

  public SuppliedAccessTokenPublisher(Supplier<String> tokenSupplier) {
    this.tokenSupplier = tokenSupplier;
  }

  @Override
  public void subscribe(Flow.Subscriber<? super String> subscriber) {
    subscriber.onSubscribe(new Flow.Subscription() {
      @Override
      public void request(long n) {}
      @Override
      public void cancel() {}
    });
    subscriber.onNext(tokenSupplier.get());
  }
}
