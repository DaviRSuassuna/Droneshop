package br.com.droneshop.pagamento.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PagamentoBrickRequestDTO(
        @Size(max = 200, message = "Token de cartão inválido (back)") String token,
        @NotBlank(message = "Informe o meio de pagamento (back)")
        @Size(max = 50, message = "Meio de pagamento inválido (back)") String paymentMethodId,
        @Size(max = 50, message = "Emissor do cartão inválido (back)") String issuerId,
        Integer installments,
        @NotNull(message = "Informe o pagador (back)") @Valid Pagador payer) {

    public record Pagador(
            @NotBlank(message = "Informe o e-mail do pagador (back)")
            @Email(message = "E-mail do pagador inválido (back)")
            @Size(max = 254, message = "E-mail do pagador inválido (back)") String email,
            @Valid Identificacao identification) {
    }

    public record Identificacao(
            @NotBlank(message = "Informe o tipo de documento (back)")
            @Size(max = 20, message = "Tipo de documento inválido (back)") String type,
            @NotBlank(message = "Informe o número do documento (back)")
            @Size(max = 30, message = "Número do documento inválido (back)") String number) {
    }
}
