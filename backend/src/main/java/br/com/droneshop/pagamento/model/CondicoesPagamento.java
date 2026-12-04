package br.com.droneshop.pagamento.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.stream.Stream;

/**
 * Condições de pagamento da loja, tiradas do protótipo: Pix com 5% de desconto sobre o total e
 * cartão em até 12 vezes sem juros, com o número de parcelas pela faixa de valor.
 * O front repete estas faixas em core/utils/pagamento.ts.
 */
public final class CondicoesPagamento {

    public static final BigDecimal PERCENTUAL_PIX = BigDecimal.valueOf(5);

    private CondicoesPagamento() {
    }

    /** Máximo de parcelas sem juros: abaixo de R$ 300 só à vista; 6x até R$ 2 mil; 10x até R$ 4 mil; depois 12x. */
    public static int maxParcelas(BigDecimal valor) {
        if (valor == null || valor.compareTo(BigDecimal.valueOf(300)) < 0)
            return 1;
        if (valor.compareTo(BigDecimal.valueOf(2000)) < 0)
            return 6;
        if (valor.compareTo(BigDecimal.valueOf(4000)) < 0)
            return 10;
        return 12;
    }

    /** Opções oferecidas no checkout: o máximo da faixa, 6x e à vista. */
    public static List<Integer> opcoesParcelas(BigDecimal valor) {
        int max = maxParcelas(valor);
        return Stream.of(max, 6, 1).filter(n -> n <= max).distinct().toList();
    }

    public static BigDecimal descontoPix(BigDecimal total) {
        return total.multiply(PERCENTUAL_PIX).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }
}
