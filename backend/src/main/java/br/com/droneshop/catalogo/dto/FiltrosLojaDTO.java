package br.com.droneshop.catalogo.dto;

import java.math.BigDecimal;
import java.util.List;

/** Facetas da listagem da loja (#21). */
public record FiltrosLojaDTO(
        List<Marca> marcas,
        Preco preco,
        // grupos do protótipo com a contagem de cada opção; valor é o que vai na URL da listagem
        List<Opcao> subcategorias,
        List<Opcao> alcance,
        List<Opcao> autonomia,
        List<Opcao> anac,
        List<Opcao> compativeis,
        List<Opcao> disponibilidade
) {
    public record Marca(String slug, String nome, long quantidade) {
    }

    public record Opcao(String valor, String nome, long quantidade) {
    }

    public record Preco(BigDecimal min, BigDecimal max) {
    }
}
