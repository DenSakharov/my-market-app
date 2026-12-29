package ru.yandex.practicum.mymarket.config;

import org.springframework.http.MediaType;
import org.springframework.http.codec.multipart.FormFieldPart;
import org.springframework.security.web.server.csrf.CsrfToken;
import org.springframework.security.web.server.csrf.ServerCsrfTokenRequestHandler;
import org.springframework.security.web.server.csrf.XorServerCsrfTokenRequestAttributeHandler;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

public final class MultipartCsrfTokenRequestHandler
        implements ServerCsrfTokenRequestHandler {

    private final XorServerCsrfTokenRequestAttributeHandler delegate =
            new XorServerCsrfTokenRequestAttributeHandler();

    public MultipartCsrfTokenRequestHandler() {
        delegate.setTokenFromMultipartDataEnabled(true);
    }

    @Override
    public void handle(
            ServerWebExchange exchange,
            Mono<CsrfToken> csrfToken) {

        delegate.handle(exchange, csrfToken);
    }

    @Override
    public Mono<String> resolveCsrfTokenValue(
            ServerWebExchange exchange,
            CsrfToken csrfToken) {

        MediaType contentType =
                exchange.getRequest()
                        .getHeaders()
                        .getContentType();

        if (contentType == null
                || !MediaType.MULTIPART_FORM_DATA
                .isCompatibleWith(contentType)) {

            return delegate.resolveCsrfTokenValue(
                    exchange, csrfToken);
        }

        String headerToken = exchange.getRequest()
                .getHeaders()
                .getFirst(csrfToken.getHeaderName());

        if (headerToken != null) {
            return delegate.resolveCsrfTokenValue(
                    exchange, csrfToken);
        }

        return exchange.getMultipartData()
                .flatMap(parts -> Mono.justOrEmpty(
                        parts.getFirst(
                                csrfToken.getParameterName())))
                .ofType(FormFieldPart.class)
                .flatMap(part ->
                        delegate.resolveCsrfTokenValue(
                                exchange, csrfToken));
    }
}