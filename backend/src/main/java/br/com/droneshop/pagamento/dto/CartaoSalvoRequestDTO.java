package br.com.droneshop.pagamento.dto;

import br.com.droneshop.pagamento.dto.PagamentoCheckoutRequestDTO.Cartao;
import br.com.droneshop.pagamento.dto.PagamentoCheckoutRequestDTO.Titular;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

public record CartaoSalvoRequestDTO(
        @NotNull(message = "Informe o cartão (back)") @Valid Cartao cartao,
        @NotNull(message = "Informe os dados do titular (back)") @Valid Titular titular) {
}
