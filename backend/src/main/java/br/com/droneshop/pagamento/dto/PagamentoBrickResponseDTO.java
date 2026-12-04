package br.com.droneshop.pagamento.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import br.com.droneshop.pagamento.model.StatusPagamento;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PagamentoBrickResponseDTO(StatusPagamento status, String idPagamentoGateway, String detalheStatus,
        String qrCode, String qrCodeBase64, String ticketUrl, String codigoBarras) {
}
