package br.com.droneshop.exception;

import jakarta.ws.rs.core.Response.Status;

// Integracao externa fora do ar ou lenta demais (ex.: ViaCEP). Vira 503:
// o front entende que pode seguir com preenchimento manual.
public class ServicoExternoIndisponivelException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final Status status;

    public ServicoExternoIndisponivelException(String msg, Throwable causa) {
        this(msg, causa, Status.SERVICE_UNAVAILABLE);
    }

    public ServicoExternoIndisponivelException(String msg, Throwable causa, Status status) {
        super(msg, causa);
        this.status = status;
    }

    public Status getStatus() {
        return status;
    }
}
