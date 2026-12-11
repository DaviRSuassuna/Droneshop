package br.com.droneshop.pagamento.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record PagamentoCheckoutRequestDTO(
        @NotBlank(message = "Informe o método de pagamento (back)")
        @Pattern(regexp = "PIX|CARTAO_CREDITO", message = "Método de pagamento inválido (back)") String metodo,
        @Positive(message = "Informe uma quantidade positiva de parcelas (back)") Integer parcelas,
        @Positive(message = "Cartão salvo inválido (back)") Long idCartaoSalvo,
        @Valid Cartao cartao,
        Boolean salvarCartao,
        @Valid Titular titular,
        String documentoPagador) {

    public record Cartao(
            @NotBlank(message = "Informe o nome no cartão (back)")
            @Size(max = 150, message = "Nome no cartão inválido (back)") String titular,
            @NotBlank(message = "Informe o número do cartão (back)")
            @Pattern(regexp = "[0-9]{13,19}", message = "Número do cartão inválido (back)") String numero,
            @NotBlank(message = "Informe o mês de validade (back)")
            @Pattern(regexp = "0[1-9]|1[0-2]", message = "Mês de validade inválido (back)") String mesValidade,
            @NotBlank(message = "Informe o ano de validade (back)")
            @Pattern(regexp = "[0-9]{4}", message = "Ano de validade inválido (back)") String anoValidade,
            @NotBlank(message = "Informe o CVV (back)")
            @Pattern(regexp = "[0-9]{3,4}", message = "CVV inválido (back)") String cvv) {
    }

    public record Titular(
            @NotBlank(message = "Informe o CPF do titular (back)")
            @Pattern(regexp = "[0-9]{11}", message = "CPF do titular inválido (back)") String cpf,
            @NotBlank(message = "Informe o CEP do titular (back)")
            @Pattern(regexp = "[0-9]{8}", message = "CEP do titular inválido (back)") String cep,
            @NotBlank(message = "Informe o número do endereço (back)")
            @Size(max = 20, message = "Número do endereço inválido (back)") String numeroEndereco,
            @NotBlank(message = "Informe o telefone do titular (back)")
            @Pattern(regexp = "[0-9]{10,11}", message = "Telefone do titular inválido (back)") String telefone) {
    }
}
