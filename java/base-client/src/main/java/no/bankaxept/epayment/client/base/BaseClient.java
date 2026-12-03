package no.bankaxept.epayment.client.base;

import java.net.URL;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.concurrent.Flow;
import java.util.concurrent.Flow.Publisher;
import java.util.function.Function;
import java.util.function.Supplier;
import no.bankaxept.epayment.client.base.accesstoken.AccessTokenPublisher;
import no.bankaxept.epayment.client.base.accesstoken.EmptyAccessTokenPublisher;
import no.bankaxept.epayment.client.base.accesstoken.ScheduledAccessTokenPublisher;
import no.bankaxept.epayment.client.base.accesstoken.StaticAccessTokenPublisher;
import no.bankaxept.epayment.client.base.accesstoken.SuppliedAccessTokenPublisher;
import no.bankaxept.epayment.client.base.http.HttpClient;
import no.bankaxept.epayment.client.base.http.HttpResponse;
import no.bankaxept.epayment.client.base.spi.HttpClientProvider;

public class BaseClient {

  private final HttpClient httpClient;
  private final AccessTokenPublisher tokenPublisher;

  private BaseClient(HttpClient httpClient, AccessTokenPublisher tokenPublisher) {
    this.httpClient = httpClient;
    this.tokenPublisher = tokenPublisher;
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

  public Flow.Publisher<HttpResponse> get(
      String uri,
      Map<String, List<String>> headers
  ) {
    return httpClient.get(uri, filterHeaders(headers, null, false));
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
    return httpClient.post(uri, body, filterHeaders(headers, correlationId, true));
  }

  public Flow.Publisher<HttpResponse> delete(
      String uri,
      String correlationId
  ) {
    return httpClient.delete(uri, filterHeaders(Map.of(), correlationId, false));
  }

  public Flow.Publisher<HttpResponse> put(
      String uri,
      Flow.Publisher<String> body,
      String correlationId
  ) {
    return httpClient.put(uri, body, filterHeaders(Map.of(), correlationId, true));
  }

  public void shutDown() {
    tokenPublisher.shutDown();
  }

  public static class Builder {

    private final URL resourceServerUrl;
    private final Function<Publisher<HttpResponse>, Publisher<HttpResponse>> transformer;
    private Supplier<AccessTokenPublisher> tokenPublisher = EmptyAccessTokenPublisher::new;

    public Builder(URL resourceServerUrl) {
      this(resourceServerUrl, Function.identity());
    }

    public Builder(URL resourceServerUrl, Function<Publisher<HttpResponse>, Publisher<HttpResponse>> transformer) {
      this.resourceServerUrl = resourceServerUrl;
      this.transformer = transformer;
    }

    public Builder withStaticToken(String token) {
      this.tokenPublisher = () -> new StaticAccessTokenPublisher(token);
      return this;
    }

    public Builder withSuppliedToken(Supplier<String> tokenSupplier) {
      this.tokenPublisher = () -> new SuppliedAccessTokenPublisher(tokenSupplier);
      return this;
    }

    public Builder withScheduledToken(URL authorizationServerUrl, String id, String secret) {
      return withScheduledToken(authorizationServerUrl, id, secret, Clock.systemDefaultZone());
    }

    public Builder withScheduledToken(URL authorizationServerUrl, String id, String secret, Clock clock) {
      this.tokenPublisher = () -> new ScheduledAccessTokenPublisher.Builder()
          .httpClient(createHttpClient(null))
          .url(authorizationServerUrl)
          .clientCredentials(id, secret)
          .clock(clock)
          .build();
      return this;
    }

    public BaseClient build() {
      var accessTokenPublisher = tokenPublisher.get();
      var httpClient = createHttpClient(
          accessTokenPublisher instanceof EmptyAccessTokenPublisher ? null : accessTokenPublisher
      );
      return new BaseClient(httpClient, accessTokenPublisher);
    }

    private HttpClient createHttpClient(Publisher<String> accessTokenPublisher) {
      return ServiceLoader.load(HttpClientProvider.class)
          .findFirst()
          .map(provider -> provider.create(resourceServerUrl.toString(), transformer, accessTokenPublisher))
          .orElseThrow(() -> new IllegalStateException("HttpClientProvider SPI implementation must be provided"));
    }
  }


}
