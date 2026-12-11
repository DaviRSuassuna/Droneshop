package br.com.droneshop.pedido.dto;

import java.math.BigDecimal;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

public record ItemPedidoResponseDTO(
    Long id,
    ProdutoResumo produto,
    int quantidade,
    BigDecimal precoUnitarioCongelado,
    BigDecimal subtotal,
    boolean exigeNumeroSerie,
    @JsonInclude(JsonInclude.Include.NON_NULL) List<UnidadeResumo> unidades
) {
    public record ProdutoResumo(Long id, String sku, String nome, String imagemPrincipal) {
    }

    public record UnidadeResumo(Long id, String numeroSerie) {
    }
}
