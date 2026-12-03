package no.bankaxept.epayment.client.base.spi;

import java.util.concurrent.Flow.Publisher;
import java.util.function.Function;
import no.bankaxept.epayment.client.base.http.HttpClient;
import no.bankaxept.epayment.client.base.http.HttpResponse;

public interface HttpClientProvider {

  default HttpClient create(String baseurl) {
    return create(baseurl, Function.identity(), null);
  }

  default HttpClient create(String baseurl, Function<Publisher<HttpResponse>, Publisher<HttpResponse>> transformer) {
    return create(baseurl, transformer, null);
  }

  HttpClient create(
      String baseurl,
      Function<Publisher<HttpResponse>, Publisher<HttpResponse>> transformer,
      Publisher<String> accessTokenPublisher
  );

}
