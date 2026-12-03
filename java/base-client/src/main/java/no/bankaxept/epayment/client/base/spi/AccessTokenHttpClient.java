package no.bankaxept.epayment.client.base.spi;

import static no.bankaxept.epayment.client.base.spi.HttpClientProvider.ACCESS_TOKEN_TIMEOUT;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Flow.Publisher;
import no.bankaxept.epayment.client.base.accesstoken.AccessTokenSubscriber;
import no.bankaxept.epayment.client.base.http.HttpClient;
import no.bankaxept.epayment.client.base.http.HttpResponse;

final class AccessTokenHttpClient implements HttpClient {

  private final HttpClient httpClient;
  private final Publisher<String> accessTokenPublisher;

  AccessTokenHttpClient(HttpClient httpClient, Publisher<String> accessTokenPublisher) {
    this.httpClient = httpClient;
    this.accessTokenPublisher = accessTokenPublisher;
  }

  @Override
  public Publisher<HttpResponse> get(String uri, Map<String, List<String>> headers) {
    return httpClient.get(uri, withAccessToken(headers));
  }

  @Override
  public Publisher<HttpResponse> post(String uri, Publisher<String> bodyPublisher, Map<String, List<String>> headers) {
    return httpClient.post(uri, bodyPublisher, withAccessToken(headers));
  }

  @Override
  public Publisher<HttpResponse> delete(String uri, Map<String, List<String>> headers) {
    return httpClient.delete(uri, withAccessToken(headers));
  }

  @Override
  public Publisher<HttpResponse> put(String uri, Publisher<String> bodyPublisher, Map<String, List<String>> headers) {
    return httpClient.put(uri, bodyPublisher, withAccessToken(headers));
  }

  private Map<String, List<String>> withAccessToken(Map<String, List<String>> headers) {
    var headersWithAccessToken = new LinkedHashMap<>(headers);
    headersWithAccessToken.put(
        "Authorization",
        List.of("Bearer " + new AccessTokenSubscriber(accessTokenPublisher).get(ACCESS_TOKEN_TIMEOUT))
    );
    return headersWithAccessToken;
  }
}
