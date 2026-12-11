package br.com.droneshop.estoque.repository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import br.com.droneshop.estoque.model.StatusUnidade;
import br.com.droneshop.estoque.model.UnidadeIndividual;
import io.quarkus.hibernate.orm.panache.PanacheQuery;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.LockModeType;

@ApplicationScoped
public class UnidadeIndividualRepository implements PanacheRepository<UnidadeIndividual> {

    public UnidadeIndividual porSerie(String serie) {
        return find("lower(numeroSerie) = ?1", serie.toLowerCase()).firstResult();
    }

    public List<UnidadeIndividual> doItem(Long idItem) {
        return list("itemPedido.id", idItem);
    }

    public List<UnidadeIndividual> doPedido(Long idPedido) {
        return list("itemPedido.pedido.id = ?1 order by id", idPedido);
    }

    public List<UnidadeIndividual> porIdsComBloqueio(List<Long> ids) {
        return find("id in ?1 order by id", ids).withLock(LockModeType.PESSIMISTIC_WRITE).list();
    }

    public PanacheQuery<UnidadeIndividual> filtrar(String serie, Long idProduto, StatusUnidade status,
            boolean antigasPrimeiro) {
        StringBuilder q = new StringBuilder("1 = 1");
        Map<String, Object> p = new HashMap<>();
        if (serie != null && !serie.isBlank()) {
            q.append(" and lower(numeroSerie) like :serie escape '!'");
            String trecho = serie.trim().toLowerCase().replace("!", "!!").replace("%", "!%").replace("_", "!_");
            p.put("serie", "%" + trecho + "%");
        }
        if (idProduto != null) {
            q.append(" and produto.id = :produto");
            p.put("produto", idProduto);
        }
        if (status != null) {
            q.append(" and status = :status");
            p.put("status", status);
        }
        return find(q + (antigasPrimeiro ? " order by id asc" : " order by id desc"), p);
    }

    /** Unidades VENDIDA de pedidos do cliente; mais recente primeiro (#88). */
    public List<UnidadeIndividual> doCliente(Long idUsuario) {
        return list("status = ?1 and itemPedido.pedido.cliente.usuario.id = ?2 order by itemPedido.pedido.dataCadastro desc, id desc",
                StatusUnidade.VENDIDA, idUsuario);
    }

    public UnidadeIndividual doCliente(Long id, Long idUsuario) {
        return find("id = ?1 and status = ?2 and itemPedido.pedido.cliente.usuario.id = ?3", id, StatusUnidade.VENDIDA,
                idUsuario).firstResult();
    }
}
