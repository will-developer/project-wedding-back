package br.com.wedding.api.config;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;

import br.com.wedding.api.payment.mercadopago.MercadoPagoCheckoutClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
public class MercadoPagoConfig {

    @Bean
    public MercadoPagoCheckoutClient mercadoPagoCheckoutClient(
            @Value("${app.mercado-pago.base-url}") URI baseUrl,
            @Value("${app.mercado-pago.access-token}") String accessToken,
            @Value("${app.mercado-pago.exclude-wallet}") boolean excludeWallet,
            @Value("${app.mercado-pago.credit-card-interest-free-installments}") int interestFreeInstallments) {
        if (!"https".equalsIgnoreCase(baseUrl.getScheme()) || baseUrl.getHost() == null
                || baseUrl.getUserInfo() != null || baseUrl.getQuery() != null || baseUrl.getFragment() != null) {
            throw new IllegalArgumentException("Mercado Pago base URL must be an HTTPS endpoint.");
        }

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(10));
        RestClient restClient = RestClient.builder()
                .baseUrl(baseUrl.toString())
                .requestFactory(requestFactory)
                .build();
        return new MercadoPagoCheckoutClient(restClient, accessToken, excludeWallet, interestFreeInstallments);
    }
}
