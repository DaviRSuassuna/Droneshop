package br.com.droneshop.pagamento.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record WebhookAsaasDTO(Pagamento payment) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Pagamento(String id) {
    }
}
