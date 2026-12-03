package no.bankaxept.epayment.client.test.base;

import java.net.MalformedURLException;
import java.net.URL;
import no.bankaxept.epayment.client.base.accesstoken.ScheduledAccessTokenPublisher;
import org.junit.jupiter.api.Test;
import reactor.adapter.JdkFlowAdapter;
import reactor.test.StepVerifier;

public class BaseClientIT {

  @Test
  public void accessToken() throws MalformedURLException {
    var publisher = JdkFlowAdapter.flowPublisherToFlux(
        new ScheduledAccessTokenPublisher.Builder()
            .url(new URL(System.getenv("AUTHORIZATION_SERVER_URL")))
            .clientCredentials(System.getenv("CLIENT_ID_COMPLEX_SECRET"), System.getenv("CLIENT_SECRET_COMPLEX_SECRET"))
            .build()
    ).elementAt(0);
    StepVerifier.create(publisher)
        .expectNextMatches(s -> s.startsWith("eyJ"))
        .verifyComplete();
  }

}
