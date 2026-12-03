package no.bankaxept.epayment.client.test.webflux;

import static com.github.tomakehurst.wiremock.client.WireMock.findUnmatchedRequests;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.ok;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import com.github.tomakehurst.wiremock.matching.ContainsPattern;
import com.github.tomakehurst.wiremock.matching.EqualToPattern;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import no.bankaxept.epayment.client.base.accesstoken.ScheduledAccessTokenPublisher;
import no.bankaxept.epayment.client.base.http.HttpClient;
import no.bankaxept.epayment.client.base.http.HttpResponse;
import no.bankaxept.epayment.client.webflux.WebFluxClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import reactor.adapter.JdkFlowAdapter;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;


@WireMockTest
public class WebFluxHttpClientTest {

  private HttpClient client;

  @BeforeEach
  public void setup(WireMockRuntimeInfo wmRuntimeInfo) {
    client = new WebFluxClient("http://localhost:" + wmRuntimeInfo.getHttpPort());
  }

  @AfterEach
  public void cleanUp() {
    assertThat(findUnmatchedRequests()).isEmpty();
  }

  @Test
  public void simple_request_no_body_no_headers() {
    stubFor(post("/test").willReturn(ok()));
    Flux<HttpResponse> fluxPublisher = JdkFlowAdapter.flowPublisherToFlux(client.post(
        "/test",
        JdkFlowAdapter.publisherToFlowPublisher(Mono.just("")),
        Map.of()
    ));
    StepVerifier.create(fluxPublisher)
        .expectNext(new HttpResponse(200, ""))
        .verifyComplete();
  }

  @Test
  public void simple_request_empty_body_no_headers() {
    stubFor(post("/test").willReturn(ok().withBody("response")));
    var publisher = client.post("/test", JdkFlowAdapter.publisherToFlowPublisher(Mono.empty()), Map.of());
    StepVerifier.create(JdkFlowAdapter.flowPublisherToFlux(publisher))
        .expectNext(new HttpResponse(200, "response"))
        .verifyComplete();
  }

  @Test
  public void simple_request_with_body_and_header() {
    stubFor(post("/test")
        .withHeader("test-header", new ContainsPattern("test-value"))
        .willReturn(ok().withBody("response-body")));
    var resultPublisher = client.post(
        "/test",
        JdkFlowAdapter.publisherToFlowPublisher(Mono.just("request-body")),
        Map.of("test-header", List.of("test-value"))
    );
    StepVerifier.create(JdkFlowAdapter.flowPublisherToFlux(resultPublisher))
        .expectNext(new HttpResponse(200, "response-body"))
        .verifyComplete();
  }

  @Test
  public void sends_cached_token_while_refresh_is_pending(WireMockRuntimeInfo wmRuntimeInfo) throws Exception {
    String baseUrl = wmRuntimeInfo.getHttpBaseUrl();
    var refreshStarted = new CountDownLatch(1);
    var attempts = new AtomicInteger();
    var tokenClient = new WebFluxClient(baseUrl, response -> Mono.defer(() -> {
      if (attempts.incrementAndGet() == 1)
        return response;
      refreshStarted.countDown();
      return Mono.never();
    }));
    stubFor(post("/token").willReturn(ok("{\"access_token\":\"cached\",\"expires_in\":10}")));
    stubFor(get("/test").withHeader("Authorization", new EqualToPattern("Bearer cached")).willReturn(ok()));
    var tokens = new ScheduledAccessTokenPublisher.Builder()
        .httpClient(tokenClient)
        .url(URI.create(baseUrl + "/token").toURL())
        .clientCredentials("id", "secret")
        .clock(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))
        .build();
    try {
      assertThat(refreshStarted.await(5, TimeUnit.SECONDS)).isTrue();
      var resourceClient = new WebFluxClient(baseUrl, Function.identity(), tokens);
      StepVerifier.create(JdkFlowAdapter.flowPublisherToFlux(resourceClient.get("/test", Map.of())))
          .expectNext(new HttpResponse(200, ""))
          .expectComplete()
          .verify(Duration.ofSeconds(5));
    } finally {
      tokens.shutDown();
    }
  }

  @Test
  public void each_subscription_uses_latest_access_token_from_constructor(WireMockRuntimeInfo wmRuntimeInfo) {
    var tokenCount = new AtomicInteger();
    client = new WebFluxClient(
        "http://localhost:" + wmRuntimeInfo.getHttpPort(),
        Function.identity(),
        JdkFlowAdapter.publisherToFlowPublisher(Mono.fromSupplier(() -> "token-" + tokenCount.incrementAndGet()))
    );
    stubFor(get("/test").withHeader("Authorization", new EqualToPattern("Bearer token-1")).willReturn(ok("first")));
    stubFor(get("/test").withHeader("Authorization", new EqualToPattern("Bearer token-2")).willReturn(ok("second")));
    var publisher = client.get("/test", Map.of());

    StepVerifier.create(JdkFlowAdapter.flowPublisherToFlux(publisher))
        .expectNext(new HttpResponse(200, "first"))
        .verifyComplete();
    StepVerifier.create(JdkFlowAdapter.flowPublisherToFlux(publisher))
        .expectNext(new HttpResponse(200, "second"))
        .verifyComplete();
  }

}
