package br.com.droneshop.pedido.service;

import java.time.LocalDateTime;

import br.com.droneshop.exception.ConflitoException;
import br.com.droneshop.exception.ResourceNotFoundException;
import br.com.droneshop.pedido.model.Entrega;
import br.com.droneshop.pedido.model.EventoRastreio;
import br.com.droneshop.pedido.model.Pedido;
import br.com.droneshop.pedido.model.StatusPedido;
import br.com.droneshop.pedido.repository.PedidoRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;

/** Código de rastreio e eventos da entrega (#31). */
@ApplicationScoped
public class RastreioService {

    @Inject
    PedidoRepository pedidos;

    @Inject
    Event<PedidoRastreioMensagem> eventoCriado;

    public Pedido pedido(Long id) {
        return exigirPedido(pedidos.findById(id));
    }

    private Pedido pedidoComBloqueio(Long id) {
        return exigirPedido(pedidos.find("id", id).withLock(LockModeType.PESSIMISTIC_WRITE).firstResult());
    }

    private static Pedido exigirPedido(Pedido p) {
        if (p == null)
            throw new ResourceNotFoundException("Pedido não encontrado.");
        return p;
    }

    private static Entrega entrega(Pedido p) {
        if (p.getEntrega() == null)
            throw new ConflitoException("Este pedido não tem entrega.");
        return p.getEntrega();
    }

    @Transactional
    public void codigo(Long idPedido, String codigo) {
        entrega(pedidoComBloqueio(idPedido)).setCodigoRastreio(codigo.trim().toUpperCase());
    }

    @Transactional
    public EventoRastreio evento(Long idPedido, String descricao, String localizacao, LocalDateTime dataHora) {
        Pedido p = pedidoComBloqueio(idPedido);
        Entrega e = entrega(p);
        if (p.getStatus() != StatusPedido.ENVIADO && p.getStatus() != StatusPedido.ENTREGUE)
            throw new ConflitoException("O rastreio começa quando o pedido é enviado.");
        EventoRastreio ev = new EventoRastreio();
        ev.setEntrega(e);
        ev.setDescricao(descricao.trim());
        ev.setLocalizacao(localizacao == null || localizacao.isBlank() ? null : localizacao.trim());
        ev.setDataHora(dataHora == null ? LocalDateTime.now() : dataHora);
        e.getEventos().add(ev);
        pedidos.getEntityManager().persist(ev);
        eventoCriado.fire(new PedidoRastreioMensagem(idPedido, ev.getId()));
        return ev;
    }
}
