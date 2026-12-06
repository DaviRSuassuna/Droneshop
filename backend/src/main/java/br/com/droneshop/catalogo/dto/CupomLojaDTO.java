package br.com.droneshop.catalogo.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Cupom vigente marcado "Exibir na página Ofertas": só o que o cliente precisa para usar. */
public record CupomLojaDTO(
        String codigo,
        String tipoDesconto,
        BigDecimal valor,
        BigDecimal valorMinimo,
        LocalDateTime dataFim,
        boolean primeiroPedido
) {
}
