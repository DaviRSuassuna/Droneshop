package br.com.droneshop.catalogo.dto;

import java.math.BigDecimal;

/** Card de produto nas ofertas e nos acessórios compatíveis: o bastante para foto, marca e specs. */
public record ProdutoLojaResumoDTO(
        Long id,
        String nome,
        String slug,
        BigDecimal precoMinimo,
        String marca,
        String imagemPrincipal,
        String resumo
) {
}
