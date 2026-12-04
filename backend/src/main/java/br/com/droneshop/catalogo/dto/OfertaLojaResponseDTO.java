package br.com.droneshop.catalogo.dto;

import java.math.BigDecimal;

public record OfertaLojaResponseDTO(
        ProdutoLojaResumoDTO produto,
        BigDecimal precoDe,
        BigDecimal precoPor,
        PromocaoLojaResumoDTO promocao,
        // unidades vendidas com esta promoção e as que ainda há em estoque ("72% vendido",
        // "Restam 12 unidades neste preço" no protótipo); nulos no kit
        Long vendidas,
        Integer disponivel
) {
}
