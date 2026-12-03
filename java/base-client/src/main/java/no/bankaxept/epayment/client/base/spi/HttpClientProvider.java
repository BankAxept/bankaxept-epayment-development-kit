package no.bankaxept.epayment.client.base.spi;

import java.time.Duration;
import no.bankaxept.epayment.client.base.http.HttpClient;
import no.bankaxept.epayment.client.base.http.HttpResponse;
import java.util.concurrent.Flow.Publisher;
import java.util.function.Function;

public interface HttpClientProvider {

  Duration ACCESS_TOKEN_TIMEOUT = Duration.ofSeconds(10);

  HttpClient create(String baseurl, Function<Publisher<HttpResponse>, Publisher<HttpResponse>> transformer);

  default HttpClient create(
      String baseurl,
      Function<Publisher<HttpResponse>, Publisher<HttpResponse>> transformer,
      Publisher<String> accessTokenPublisher
  ) {
    var httpClient = create(baseurl, transformer);
    return accessTokenPublisher == null ? httpClient : new AccessTokenHttpClient(httpClient, accessTokenPublisher);
  }
}
