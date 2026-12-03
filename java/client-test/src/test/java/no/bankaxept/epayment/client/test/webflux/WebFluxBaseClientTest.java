package no.bankaxept.epayment.client.test.webflux;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.absent;
import static com.github.tomakehurst.wiremock.client.WireMock.forbidden;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.ok;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.removeStub;
import static com.github.tomakehurst.wiremock.client.WireMock.serverError;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.unauthorized;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.github.tomakehurst.wiremock.client.MappingBuilder;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.matching.EqualToPattern;
import java.net.URL;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import no.bankaxept.epayment.client.base.AccessFailed;
import no.bankaxept.epayment.client.base.BaseClient;
import no.bankaxept.epayment.client.base.http.HttpResponse;
import no.bankaxept.epayment.client.base.http.HttpStatus;
import no.bankaxept.epayment.client.base.http.HttpStatusException;
import no.bankaxept.epayment.client.test.AbstractBaseClientWireMockTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import reactor.adapter.JdkFlowAdapter;
import reactor.core.scheduler.Schedulers;
import reactor.test.StepVerifier;
import java.net.MalformedURLException;

public class WebFluxBaseClientTest extends AbstractBaseClientWireMockTest {

  @BeforeEach
  public void setup(WireMockRuntimeInfo wmRuntimeInfo) throws MalformedURLException {
    super.setup(wmRuntimeInfo);
    stubFor(testEndpointMapping());
  }

  @Nested
  @DisplayName("Scheduled token tests")
  public class WebfluxAccessTokenErrorTests {

    @BeforeEach
    public void setup(WireMockRuntimeInfo wmRuntimeInfo) throws MalformedURLException {
      WireMock.stubFor(tokenEndpointMapping(validTokenResponse("scheduled-token")));
      baseClient = createScheduledBaseClient(wmRuntimeInfo.getHttpPort());
      stubFor(testEndpointMapping("scheduled-token"));
    }

    @Test
    public void should_add_all_relevant_headers_with_scheduled_token() {
      StepVerifier.create(JdkFlowAdapter.flowPublisherToFlux(baseClient.post("/test", emptyPublisher(), "1")))
          .expectNext(new HttpResponse(200, ""))
          .verifyComplete();
    }

    @Test
    public void should_fail_if_client_error_when_fetching_token(WireMockRuntimeInfo wmRuntimeInfo) throws MalformedURLException {
      stubFor(tokenEndpointMapping(forbidden()));
      baseClient = createScheduledBaseClient(wmRuntimeInfo.getHttpPort());
      StepVerifier.create(JdkFlowAdapter.flowPublisherToFlux(baseClient.post("/test", emptyPublisher(), "1")))
          .expectErrorSatisfies(error -> assertThat(error).isInstanceOf(AccessFailed.class)
              .cause().isInstanceOf(HttpStatusException.class)
              .hasFieldOrPropertyWithValue("HttpStatus", new HttpStatus(403)))
          .verify();
    }

    @Test
    public void should_fail_if_connection_reset_when_fetching_token(WireMockRuntimeInfo wmRuntimeInfo) throws MalformedURLException {
      stubFor(tokenEndpointMapping(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));
      baseClient = createScheduledBaseClient(wmRuntimeInfo.getHttpPort());
      StepVerifier.create(JdkFlowAdapter.flowPublisherToFlux(baseClient.post("/test", emptyPublisher(), "1")))
          .expectError(AccessFailed.class)
          .verify();
    }

    @Test
    public void new_token_is_fetched_after_error(WireMockRuntimeInfo wmRuntimeInfo) throws MalformedURLException {
      stubFor(tokenEndpointMapping(serverError()));
      baseClient = createScheduledBaseClient(wmRuntimeInfo.getHttpPort());
      StepVerifier.create(JdkFlowAdapter.flowPublisherToFlux(baseClient.post("/test", emptyPublisher(), "1")))
          .expectErrorSatisfies(error -> assertThat(error).isInstanceOf(AccessFailed.class)
              .cause().isInstanceOf(HttpStatusException.class)
              .hasFieldOrPropertyWithValue("HttpStatus", new HttpStatus(500)))
          .verify();
      removeStub(tokenEndpointMapping(serverError()));
      stubFor(tokenEndpointMapping(validTokenResponse()));
      StepVerifier.create(JdkFlowAdapter.flowPublisherToFlux(baseClient.post("/test", emptyPublisher(), "1")))
          .expectNext(new HttpResponse(200, ""))
          .verifyComplete();        //Added delay for consistency
    }
  }

  @Test
  public void retry_in_transformer_uses_latest_access_token(WireMockRuntimeInfo wmRuntimeInfo) throws MalformedURLException {
    var tokenCount = new AtomicInteger();
    baseClient = new BaseClient.Builder(
        new URL("http://localhost:" + wmRuntimeInfo.getHttpPort()),
        response -> JdkFlowAdapter.publisherToFlowPublisher(JdkFlowAdapter.flowPublisherToFlux(response).retry(1))
    )
        .withSuppliedToken(() -> {
          assertThat(Schedulers.isInNonBlockingThread()).isFalse();
          return "token-" + tokenCount.incrementAndGet();
        })
        .build();
    stubFor(post("/test")
        .withHeader("Authorization", new EqualToPattern("Bearer token-1"))
        .willReturn(unauthorized()));
    stubFor(testEndpointMapping("token-2"));

    StepVerifier.create(JdkFlowAdapter.flowPublisherToFlux(baseClient.post("/test", emptyPublisher(), "1")))
        .expectNext(new HttpResponse(200, ""))
        .verifyComplete();
    assertThat(tokenCount).hasValue(2);
  }

  @Test
  public void client_without_token_sends_no_authorization_and_shuts_down(WireMockRuntimeInfo wmRuntimeInfo)
      throws MalformedURLException {
    var client = new BaseClient.Builder(new URL("http://localhost:" + wmRuntimeInfo.getHttpPort())).build();
    stubFor(get("/no-auth").withHeader("Authorization", absent()).willReturn(ok()));

    StepVerifier.create(JdkFlowAdapter.flowPublisherToFlux(client.get("/no-auth", Map.of())))
        .expectNext(new HttpResponse(200, ""))
        .verifyComplete();
    assertThatCode(client::shutDown).doesNotThrowAnyException();
  }

  private MappingBuilder testEndpointMapping() {
    return testEndpointMapping("a-token");
  }


  private MappingBuilder testEndpointMapping(String token) {
    return post("/test")
        .withHeader("Authorization", new EqualToPattern("Bearer " + token))
        .withHeader("X-Correlation-Id", new EqualToPattern("1"))
        .willReturn(ok());
  }

}
