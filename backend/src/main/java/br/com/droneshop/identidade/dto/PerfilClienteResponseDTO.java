package br.com.droneshop.identidade.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

import br.com.droneshop.identidade.model.PerfilPiloto;
import br.com.droneshop.identidade.model.TipoPessoa;

public record PerfilClienteResponseDTO(
    String nome,
    String email,
    TipoPessoa tipoPessoa,
    String documento,
    String telefone,
    LocalDate dataNascimento,
    PerfilPiloto perfilPiloto,
    LocalDateTime senhaAlteradaEm
) {
}
