package no.bankaxept.epayment.client.base;

import java.net.URL;
import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.concurrent.Flow;
import java.util.concurrent.Flow.Publisher;
import java.util.function.Function;
import java.util.function.Supplier;
import no.bankaxept.epayment.client.base.accesstoken.AccessTokenPublisher;
import no.bankaxept.epayment.client.base.accesstoken.AccessTokenSubscriber;
import no.bankaxept.epayment.client.base.accesstoken.EmptyAccessTokenPublisher;
import no.bankaxept.epayment.client.base.accesstoken.ScheduledAccessTokenPublisher;
import no.bankaxept.epayment.client.base.accesstoken.StaticAccessTokenPublisher;
import no.bankaxept.epayment.client.base.accesstoken.SuppliedAccessTokenPublisher;
import no.bankaxept.epayment.client.base.http.HttpClient;
import no.bankaxept.epayment.client.base.http.HttpResponse;
import no.bankaxept.epayment.client.base.spi.HttpClientProvider;

public class BaseClient {

  private final static Duration tokenTimeout = Duration.ofSeconds(10);

  private final HttpClient httpClient;
  private final AccessTokenPublisher tokenPublisher;

  private BaseClient(HttpClient httpClient, AccessTokenPublisher tokenPublisher) {
    this.httpClient = httpClient;
    this.tokenPublisher = tokenPublisher == null ? new EmptyAccessTokenPublisher() : tokenPublisher;
  }

  private Map<String, List<String>> filterHeaders(
      Map<String, List<String>> headers,
      String correlationId,
      boolean hasBody
  ) {
    var filteredHeaders = new LinkedHashMap<>(headers);
    if (correlationId != null) {
      filteredHeaders.put("X-Correlation-Id", List.of(correlationId));
    }
    if (hasBody && !headers.containsKey("Content-Type"))
      filteredHeaders.put("Content-Type", List.of("application/json"));
    return filteredHeaders;
  }

  /**
   * The access token is resolved when the returned publisher is subscribed to, without blocking the calling thread.
   * Failing to obtain a token is signalled to the subscriber as {@link AccessFailed}.
   */
  private Flow.Publisher<HttpResponse> authorized(
      Map<String, List<String>> headers,
      Function<Map<String, List<String>>, Flow.Publisher<HttpResponse>> request
  ) {
    if (tokenPublisher instanceof EmptyAccessTokenPublisher) {
      return request.apply(headers);
    }
    return new DeferredPublisher<String, HttpResponse>(
        () -> new AccessTokenSubscriber(tokenPublisher).toFuture(tokenTimeout),
        token -> {
          var authorizedHeaders = new LinkedHashMap<>(headers);
          authorizedHeaders.put("Authorization", List.of("Bearer " + token));
          return request.apply(authorizedHeaders);
        }
    );
  }

  public Flow.Publisher<HttpResponse> get(
      String uri,
      Map<String, List<String>> headers
  ) {
    return authorized(filterHeaders(headers, null, false), h -> httpClient.get(uri, h));
  }

  public Flow.Publisher<HttpResponse> post(
      String uri,
      Flow.Publisher<String> body,
      String correlationId
  ) {
    return post(uri, body, correlationId, Map.of());
  }

  public Flow.Publisher<HttpResponse> post(
      String uri,
      Flow.Publisher<String> body,
      String correlationId,
      Map<String, List<String>> headers
  ) {
    return authorized(filterHeaders(headers, correlationId, true), h -> httpClient.post(uri, body, h));
  }

  public Flow.Publisher<HttpResponse> delete(
      String uri,
      String correlationId
  ) {
    return authorized(filterHeaders(Map.of(), correlationId, false), h -> httpClient.delete(uri, h));
  }

  public Flow.Publisher<HttpResponse> put(
      String uri,
      Flow.Publisher<String> body,
      String correlationId
  ) {
    return authorized(filterHeaders(Map.of(), correlationId, true), h -> httpClient.put(uri, body, h));
  }

  public void shutDown() {
    tokenPublisher.shutDown();
  }

  public static class Builder {

    private final HttpClient httpClient;
    private AccessTokenPublisher tokenPublisher;

    public Builder(URL resourceServerUrl) {
      this(resourceServerUrl, Function.identity());
    }

    public Builder(URL resourceServerUrl, Function<Publisher<HttpResponse>, Publisher<HttpResponse>> transformer) {
      this.httpClient = ServiceLoader.load(HttpClientProvider.class)
          .findFirst()
          .map(httpClientProvider -> httpClientProvider.create(resourceServerUrl.toString(), transformer))
          .orElseThrow(() -> new IllegalStateException("HttpClientProvider SPI implementation must be provided"));
    }

    public Builder withStaticToken(String token) {
      this.tokenPublisher = new StaticAccessTokenPublisher(token);
      return this;
    }

    public Builder withSuppliedToken(Supplier<String> tokenSupplier) {
      this.tokenPublisher = new SuppliedAccessTokenPublisher(tokenSupplier);
      return this;
    }

    /**
     * Uses the first token emitted by the given publisher for each request. Prefer this over
     * {@link #withSuppliedToken(Supplier)} when the token is obtained asynchronously, as it avoids blocking.
     */
    public Builder withTokenPublisher(Flow.Publisher<String> tokenPublisher) {
      this.tokenPublisher = tokenPublisher::subscribe;
      return this;
    }

    public Builder withScheduledToken(URL authorizationServerUrl, String id, String secret) {
      this.tokenPublisher = new ScheduledAccessTokenPublisher.Builder()
          .httpClient(httpClient)
          .url(authorizationServerUrl)
          .clientCredentials(id, secret)
          .build();
      return this;
    }

    public Builder withScheduledToken(URL authorizationServerUrl, String id, String secret, Clock clock) {
      this.tokenPublisher = new ScheduledAccessTokenPublisher.Builder()
          .httpClient(httpClient)
          .url(authorizationServerUrl)
          .clientCredentials(id, secret)
          .clock(clock)
          .build();
      return this;
    }

    public BaseClient build() {
      return new BaseClient(httpClient, tokenPublisher);
    }
  }


}
