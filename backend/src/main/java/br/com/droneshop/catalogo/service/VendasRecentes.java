package br.com.droneshop.catalogo.service;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import br.com.droneshop.catalogo.model.Produto;
import br.com.droneshop.catalogo.model.TipoProduto;
import br.com.droneshop.pedido.model.StatusPedido;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;

/** Unidades vendidas nos últimos 90 dias (pedidos pagos em diante), para ordenar e para o selo MAIS VENDIDO. */
@ApplicationScoped
public class VendasRecentes {

    private static final Set<StatusPedido> VENDIDOS = EnumSet.of(StatusPedido.PAGO, StatusPedido.SEPARACAO,
            StatusPedido.ENVIADO, StatusPedido.ENTREGUE);

    @Inject
    EntityManager em;

    /** Retrato de uma consulta: unidades por produto e o campeão de cada tipo. */
    public record Retrato(Map<Long, Long> unidades, Set<Long> campeoes) {
        public long de(Long idProduto) {
            return unidades.getOrDefault(idProduto, 0L);
        }
    }

    public Retrato consultar() {
        List<Object[]> linhas = em.createQuery("select i.produto, sum(i.quantidade) from ItemPedido i"
                + " where i.pedido.status in :s and i.pedido.dataCadastro >= :desde group by i.produto",
                Object[].class)
                .setParameter("s", VENDIDOS).setParameter("desde", LocalDateTime.now().minusDays(90))
                .getResultList();
        Map<Long, Long> unidades = new HashMap<>();
        Map<TipoProduto, Long> maior = new HashMap<>();
        Map<TipoProduto, Long> lider = new HashMap<>();
        for (Object[] l : linhas) {
            Produto produto = (Produto) l[0];
            Long id = produto.getId();
            TipoProduto tipo = produto.getTipo();
            long n = ((Number) l[1]).longValue();
            unidades.put(id, n);
            if (n > maior.getOrDefault(tipo, 0L)) {
                maior.put(tipo, n);
                lider.put(tipo, id);
            }
        }
        return new Retrato(unidades, new HashSet<>(lider.values()));
    }
}
