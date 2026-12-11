package br.com.droneshop.notificacao.service;

import java.util.Map;
import java.util.Objects;

import br.com.droneshop.atendimento.model.Chamado;
import br.com.droneshop.atendimento.service.ChamadoRespondido;
import br.com.droneshop.compra.model.Carrinho;
import br.com.droneshop.compra.service.CarrinhoAbandonado;
import br.com.droneshop.exception.ResourceNotFoundException;
import br.com.droneshop.identidade.model.Usuario;
import br.com.droneshop.pedido.mapper.PedidoResponseMapper;
import br.com.droneshop.pedido.model.EventoRastreio;
import br.com.droneshop.pedido.model.Pedido;
import br.com.droneshop.pedido.model.StatusPedido;
import br.com.droneshop.pedido.repository.NotaFiscalRepository;
import br.com.droneshop.pedido.service.PedidoCriado;
import br.com.droneshop.pedido.service.StatusPedidoAlterado;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;

import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Disparos transacionais do pedido (#32). Rodam depois do commit de quem disparou,
 * então uma falha no envio não desfaz o pedido (RNF05).
 */
@ApplicationScoped
public class DisparosNotificacao {

    @Inject
    NotificacaoService notificacoes;

    @Inject
    EntityManager em;

    @Inject
    NotaFiscalRepository notas;

    @Inject
    PreferenciaNotificacaoService preferencias;

    @ConfigProperty(name = "aeria.loja.url", defaultValue = "http://localhost:4200")
    String urlLoja;

    // marketing só para quem deu opt-in, sempre com link de descadastro (#42, RN10)
    void aoAbandonarCarrinho(@Observes(during = TransactionPhase.AFTER_SUCCESS) CarrinhoAbandonado e) {
        Object[] d = QuarkusTransaction.requiringNew().call(() -> {
            Carrinho c = em.find(Carrinho.class, e.idCarrinho());
            if (c == null || c.getCliente() == null || c.getCliente().getUsuario() == null)
                return null;
            Usuario u = c.getCliente().getUsuario();
            String token = preferencias.tokenSeHabilitado(u.getId(), "CARRINHO_ABANDONADO");
            return token == null ? null : new Object[] { u.getId(), u.getEmail(), c.getCliente().getNome(), token };
        });
        if (d == null)
            return;
        notificacoes.enviar("CARRINHO_ABANDONADO", (String) d[1], (Long) d[0], Map.of(
                "nome", d[2] == null ? "" : (String) d[2],
                "linkDescadastro", urlLoja + "/descadastro/" + d[3]));
    }

    void aoCriarPedido(@Observes(during = TransactionPhase.AFTER_SUCCESS) PedidoCriado e) {
        doPedido(e.pedido().getId(), "PEDIDO_CONFIRMADO");
    }

    void aoMudarStatus(@Observes(during = TransactionPhase.AFTER_SUCCESS) StatusPedidoAlterado e) {
        if (e.novo() == StatusPedido.ENVIADO)
            doPedido(e.pedido().getId(), "PEDIDO_ENVIADO");
    }

    void aoResponderChamado(@Observes(during = TransactionPhase.AFTER_SUCCESS) ChamadoRespondido e) {
        Object[] d = QuarkusTransaction.requiringNew().call(() -> {
            Chamado c = em.find(Chamado.class, e.idChamado());
            Usuario u = c.getCliente().getUsuario();
            return new Object[] { u.getId(), u.getEmail(), c.getCliente().getNome(), c.getProtocolo(), c.getAssunto() };
        });
        notificacoes.enviar("CHAMADO_RESPONDIDO", (String) d[1], (Long) d[0], Map.of(
                "nome", d[2] == null ? "" : (String) d[2],
                "protocolo", (String) d[3],
                "assunto", (String) d[4]));
    }

    private void doPedido(Long idPedido, String codigo) {
        DadosEmailPedido dados = dadosDoPedido(idPedido);
        notificacoes.enviar(codigo, dados.email(), dados.idUsuario(), dados.variaveis());
    }

    DadosEmailPedido dadosDoPedido(Long idPedido) {
        return QuarkusTransaction.requiringNew().call(() -> {
            Pedido p = em.find(Pedido.class, idPedido);
            Usuario u = p.getCliente().getUsuario();
            String nome = p.getCliente().getNome();
            return new DadosEmailPedido(u.getId(), u.getEmail(), Map.of(
                    "nome", nome == null ? "" : nome,
                    "numeroPedido", PedidoResponseMapper.numero(idPedido),
                    "valorTotal", String.valueOf(p.getValorTotal())));
        });
    }

    DadosEmailPedido dadosDoRastreio(Long idPedido, Long idEvento) {
        return QuarkusTransaction.requiringNew().call(() -> {
            Pedido pedido = em.find(Pedido.class, idPedido);
            EventoRastreio evento = em.find(EventoRastreio.class, idEvento);
            if (pedido == null || pedido.getEntrega() == null || evento == null
                    || !pedido.getEntrega().getId().equals(evento.getEntrega().getId()))
                throw new ResourceNotFoundException("Evento de rastreio do pedido não encontrado.");

            Usuario usuario = pedido.getCliente().getUsuario();
            return new DadosEmailPedido(usuario.getId(), usuario.getEmail(), Map.of(
                    "nome", Objects.toString(pedido.getCliente().getNome(), ""),
                    "numeroPedido", PedidoResponseMapper.numero(idPedido),
                    "descricao", evento.getDescricao(),
                    "localizacao", Objects.toString(evento.getLocalizacao(), ""),
                    "codigoRastreio", Objects.toString(pedido.getEntrega().getCodigoRastreio(), ""),
                    "linkPedido", urlLoja + "/conta/pedidos/" + idPedido));
        });
    }

    DadosEmailPedido dadosDaNotaFiscal(Long idPedido) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var nota = notas.vendaAutorizada(idPedido);
            if (nota == null)
                return null;

            var cliente = nota.getPedido().getCliente();
            Usuario usuario = cliente.getUsuario();
            return new DadosEmailPedido(usuario.getId(), usuario.getEmail(), Map.of(
                    "nome", Objects.toString(cliente.getNome(), ""),
                    "numeroPedido", PedidoResponseMapper.numero(idPedido),
                    "numeroNota", nota.getNumero(),
                    "linkPedido", urlLoja + "/conta/pedidos/" + idPedido));
        });
    }

    record DadosEmailPedido(Long idUsuario, String email, Map<String, String> variaveis) {
    }
}
