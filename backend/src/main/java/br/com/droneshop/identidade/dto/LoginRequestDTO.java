package br.com.droneshop.identidade.dto;

import jakarta.validation.constraints.NotBlank;

public record LoginRequestDTO(
        @NotBlank(message = "E-mail é obrigatório (back).")
        String email,
        @NotBlank(message = "Senha é obrigatória (back).") String senha,
        String codigoOtp,
        /** "Manter conectado" do login; ausente vale true. Desmarcado, o cookie de renovação é de sessão. */
        Boolean manterConectado) {
}
