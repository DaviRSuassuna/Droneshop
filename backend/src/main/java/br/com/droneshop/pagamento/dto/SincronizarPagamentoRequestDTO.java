package br.com.droneshop.pagamento.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SincronizarPagamentoRequestDTO(
        @NotBlank(message = "Informe o identificador do pagamento (back)")
        @Size(max = 60, message = "Identificador do pagamento muito longo (back)") String idPagamentoGateway) {
}
