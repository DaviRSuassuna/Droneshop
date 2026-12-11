package br.com.droneshop.pedido.repository;

import java.util.List;

import br.com.droneshop.pedido.model.NotaFiscal;
import br.com.droneshop.pedido.model.SituacaoNotaFiscal;
import br.com.droneshop.pedido.model.TipoOrigemNota;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class NotaFiscalRepository implements PanacheRepository<NotaFiscal> {

    public boolean existeVendaSemRejeicao(Long idPedido) {
        return count("pedido.id = ?1 and tipoOrigem = ?2 and (situacao is null or situacao <> ?3)",
                idPedido, TipoOrigemNota.VENDA, SituacaoNotaFiscal.REJEITADA) > 0;
    }

    public long quantidadeVendas(Long idPedido) {
        return count("pedido.id = ?1 and tipoOrigem = ?2", idPedido, TipoOrigemNota.VENDA);
    }

    public long ultimoNumero(String serie) {
        Long n = getEntityManager()
                .createQuery("select max(cast(n.numero as long)) from NotaFiscal n "
                        + "where n.serie = :serie and n.idExterno is null", Long.class)
                .setParameter("serie", serie).getSingleResult();
        return n == null ? 0 : n;
    }

    public List<NotaFiscal> doPedido(Long idPedido) {
        return list("pedido.id = ?1 order by id", idPedido);
    }

    public NotaFiscal vendaAutorizada(Long idPedido) {
        return find("pedido.id = ?1 and tipoOrigem = ?2 and situacao = ?3 order by id",
                idPedido, TipoOrigemNota.VENDA, SituacaoNotaFiscal.AUTORIZADA).firstResult();
    }

    public List<Long> idsEmProcessamento() {
        return getEntityManager().createQuery("select n.id from NotaFiscal n where n.situacao = :situacao order by n.id",
                Long.class).setParameter("situacao", SituacaoNotaFiscal.PROCESSANDO).getResultList();
    }
}
