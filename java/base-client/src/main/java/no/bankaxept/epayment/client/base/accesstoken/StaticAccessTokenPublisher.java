package no.bankaxept.epayment.client.base.accesstoken;


public class StaticAccessTokenPublisher extends SuppliedAccessTokenPublisher {

  public StaticAccessTokenPublisher(String token) {
    super(() -> token);
  }
}
