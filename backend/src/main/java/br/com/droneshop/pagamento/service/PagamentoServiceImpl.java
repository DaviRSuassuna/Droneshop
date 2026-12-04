package br.com.droneshop.pagamento.service;

import java.util.UUID;
import java.util.List;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.logging.Logger;

import br.com.droneshop.estoque.service.ReservaService;
import br.com.droneshop.exception.ConflitoException;
import br.com.droneshop.exception.ResourceNotFoundException;
import br.com.droneshop.exception.ServicoExternoIndisponivelException;
import br.com.droneshop.exception.ValidationException;
import br.com.droneshop.identidade.model.TipoPessoa;
import br.com.droneshop.model.OrigemRegistro;
import br.com.droneshop.pagamento.client.MercadoPagoClient;
import br.com.droneshop.pagamento.client.MercadoPagoClient.ItemPreferencia;
import br.com.droneshop.pagamento.client.MercadoPagoClient.MetodosPreferencia;
import br.com.droneshop.pagamento.client.MercadoPagoClient.NovaPreferencia;
import br.com.droneshop.pagamento.client.MercadoPagoClient.Pagador;
import br.com.droneshop.pagamento.client.MercadoPagoClient.PagamentoGateway;
import br.com.droneshop.pagamento.client.MercadoPagoClient.PreferenciaGateway;
import br.com.droneshop.pagamento.client.MercadoPagoClient.TipoPagamento;
import br.com.droneshop.pagamento.client.MercadoPagoClient.UrlsRetorno;
import br.com.droneshop.pagamento.dto.CartaoSalvoRequestDTO;
import br.com.droneshop.pagamento.dto.PagamentoRequestDTO;
import br.com.droneshop.pagamento.model.CartaoSalvo;
import br.com.droneshop.pagamento.model.MetodoPagamento;
import br.com.droneshop.pagamento.model.Pagamento;
import br.com.droneshop.pagamento.model.StatusPagamento;
import br.com.droneshop.pagamento.repository.CartaoSalvoRepository;
import br.com.droneshop.pagamento.repository.PagamentoRepository;
import br.com.droneshop.pedido.model.Pedido;
import br.com.droneshop.pedido.model.StatusPedido;
import br.com.droneshop.pedido.repository.PedidoRepository;
import br.com.droneshop.pedido.service.PedidoService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;

@ApplicationScoped
public class PagamentoServiceImpl implements PagamentoService {

    private static final Logger LOG = Logger.getLogger(PagamentoServiceImpl.class);
    private static final List<String> TIPOS_CHECKOUT = List.of(
            "bank_transfer", "ticket", "credit_card", "debit_card", "prepaid_card", "digital_currency");

    @Inject
    @RestClient
    MercadoPagoClient gateway;

    @Inject
    PagamentoRepository pagamentos;

    @Inject
    CartaoSalvoRepository cartoes;

    @Inject
    CartaoSalvoService cartoesService;

    @Inject
    PedidoRepository pedidos;

    @Inject
    PedidoService pedidoService;

    @Inject
    ReservaService reservas;

    @ConfigProperty(name = "aeria.loja.url")
    String urlLoja;

    static String metodoNoGateway(MetodoPagamento m) {
        return switch (m) {
            case PIX -> "pix";
            case BOLETO -> "bolbradesco";
            case CARTAO -> "credit_card";
            case FATURAMENTO_PJ -> "account_money";
        };
    }

    static StatusPagamento status(String statusGateway) {
        return switch (statusGateway == null ? "" : statusGateway) {
            case "approved", "authorized" -> StatusPagamento.APROVADO;
            case "rejected", "cancelled" -> StatusPagamento.RECUSADO;
            case "refunded" -> StatusPagamento.ESTORNADO;
            default -> StatusPagamento.PENDENTE;
        };
    }

    @Override
    @Transactional
    public Pagamento pagar(Long idUsuario, Long idPedido, PagamentoRequestDTO dto) {
        Pedido pedido = pedidos.doUsuario(idPedido, idUsuario);
        if (pedido == null)
            throw new ResourceNotFoundException("Pedido não encontrado.");
        MetodoPagamento metodo = MetodoPagamento.valueOf(dto.idMetodo());
        if (metodo == null)
            throw ValidationException.of("idMetodo", "Método de pagamento inválido (back)");
        if (metodo == MetodoPagamento.FATURAMENTO_PJ && pedido.getCliente().getTipoPessoa() != TipoPessoa.PJ)
            throw ValidationException.of("idMetodo", "Faturamento só para pessoa jurídica (back)");
        // o desconto Pix entrou no total do pedido: pagar de outro jeito exigiria refazer o checkout
        if (pedido.getMetodoPagamento() == MetodoPagamento.PIX && metodo != MetodoPagamento.PIX)
            throw ValidationException.of("idMetodo", "O desconto Pix vale só para pagamento no Pix (back)");
        if (pedido.getStatus() != StatusPedido.PENDENTE
                || pedido.getPagamentos().stream().anyMatch(p -> p.getStatus() == StatusPagamento.APROVADO))
            throw new ConflitoException("Este pedido não está aguardando pagamento.");

        CartaoSalvo cartao = null;
        String token = null;
        if (metodo == MetodoPagamento.CARTAO) {
            if (dto.idCartaoSalvo() != null) {
                cartao = cartoes.doUsuario(dto.idCartaoSalvo(), idUsuario);
                if (cartao == null)
                    throw ValidationException.of("idCartaoSalvo", "Cartão não encontrado (back)");
                token = cartao.getTokenGateway();
            } else {
                token = dto.tokenCartao();
            }
            if (token == null || token.isBlank())
                throw ValidationException.of("tokenCartao", "Informe o cartão (back)");
        }

        MercadoPagoClient.PagamentoGateway resposta;
        try {
            LOG.infof("Pagamento no gateway: pedido %d, método %s", pedido.getId(), metodo.getNome());
            resposta = gateway.criar(new MercadoPagoClient.NovoPagamento(pedido.getValorTotal(),
                    metodoNoGateway(metodo), token, String.valueOf(pedido.getId()),
                    metodo == MetodoPagamento.CARTAO && pedido.getParcelas() != null ? pedido.getParcelas() : null));
        } catch (ProcessingException | WebApplicationException e) {
            LOG.errorf("Falha de integração com o Mercado Pago (pedido %d): %s", pedido.getId(), e.getMessage());
            throw new ServicoExternoIndisponivelException("O meio de pagamento está fora do ar. Tente de novo.", e);
        }

        pedido.getPagamentos().forEach(p -> p.setVigente(false));
        Pagamento pagamento = new Pagamento();
        pagamento.setPedido(pedido);
        pagamento.setMetodo(metodo);
        pagamento.setValor(pedido.getValorTotal());
        pagamento.setVigente(true);
        pagamento.setGatewayTransacaoId(resposta.id());
        pagamento.setCartao(cartao);
        pagamento.setStatus(status(resposta.status()));
        pagamentos.persist(pagamento);
        pedido.getPagamentos().add(pagamento);

        if (metodo == MetodoPagamento.CARTAO && cartao == null && Boolean.TRUE.equals(dto.salvarCartao())
                && pagamento.getStatus() == StatusPagamento.APROVADO && dto.ultimosDigitos() != null)
            cartoesService.salvar(idUsuario, new CartaoSalvoRequestDTO(token, dto.ultimosDigitos(), dto.bandeira(),
                    dto.validade(), null));
        if (pagamento.getStatus() == StatusPagamento.APROVADO)
            aprovado(pagamento);
        return pagamento;
    }

    @Override
    @Transactional
    public String iniciarCheckoutPro(Long idUsuario, Long idPedido) {
        Pedido pedido = pedidoDoUsuarioComBloqueio(idUsuario, idPedido);
        List<Pagamento> tentativas = pedido.getPagamentos();
        if (pedido.getStatus() != StatusPedido.PENDENTE
                || tentativas.stream().anyMatch(p -> p.getStatus() == StatusPagamento.APROVADO))
            throw new ConflitoException("Este pedido não está aguardando pagamento.");

        MetodoPagamento metodo = pedido.getMetodoPagamento();
        if (metodo == null || metodo == MetodoPagamento.FATURAMENTO_PJ)
            throw ValidationException.of("idMetodo", "Método de pagamento indisponível no Checkout Pro (back)");

        String tipo = switch (metodo) {
            case PIX -> "bank_transfer";
            case BOLETO -> "ticket";
            case CARTAO -> "credit_card";
            case FATURAMENTO_PJ -> throw new IllegalStateException();
        };
        List<TipoPagamento> excluidos = TIPOS_CHECKOUT.stream()
                .filter(t -> !t.equals(tipo)).map(TipoPagamento::new).toList();
        Integer parcelas = metodo == MetodoPagamento.CARTAO ? pedido.getParcelas() : null;
        String retorno = urlLoja.replaceFirst("/+$", "") + "/pedido-confirmado/" + idPedido;
        NovaPreferencia preferencia = new NovaPreferencia(
                List.of(new ItemPreferencia("Pedido Aeria #" + idPedido, 1, "BRL", pedido.getValorTotal())),
                // O Mercado Pago recusa auto_return com back_url em http://localhost; fora do https o cliente volta pelo botão
                idPedido.toString(), new UrlsRetorno(retorno, retorno, retorno), retorno.startsWith("https://") ? "approved" : null,
                new Pagador(pedido.getCliente().getUsuario().getEmail()), new MetodosPreferencia(excluidos, parcelas));
        // Uma chave por tentativa: o Mercado Pago devolve a resposta guardada quando a chave se repete, inclusive um erro
        String chave = "checkout-pro-" + idPedido + "-" + UUID.randomUUID();
        PreferenciaGateway resposta;
        try {
            resposta = gateway.criarPreferencia(chave, preferencia);
        } catch (ProcessingException | WebApplicationException e) {
            LOG.errorf("Falha ao criar preferência no Mercado Pago para o pedido %d: %s %s", idPedido, e.getMessage(),
                    corpoDoErro(e));
            throw new ServicoExternoIndisponivelException("O meio de pagamento está fora do ar. Tente de novo.", e);
        }
        if (resposta == null || resposta.id() == null || resposta.id().isBlank()
                || resposta.initPoint() == null || resposta.initPoint().isBlank())
            throw new ServicoExternoIndisponivelException("Mercado Pago não retornou o link de pagamento.", null);

        tentativas.forEach(p -> p.setVigente(false));
        Pagamento pagamento = new Pagamento();
        pagamento.setPedido(pedido);
        pagamento.setMetodo(metodo);
        pagamento.setValor(pedido.getValorTotal());
        pagamento.setVigente(true);
        pagamento.setGatewayPreferenciaId(resposta.id());
        pagamento.setStatus(StatusPagamento.PENDENTE);
        pagamentos.persist(pagamento);
        tentativas.add(pagamento);
        return resposta.initPoint();
    }

    @Override
    @Transactional
    public Pagamento sincronizar(Long idUsuario, Long idPedido, String idPagamentoGateway) {
        Pedido pedido = pedidoDoUsuarioComBloqueio(idUsuario, idPedido);
        PagamentoGateway atual = consultarGateway(idPagamentoGateway, true);
        if (!idPedido.toString().equals(atual.externalReference()))
            throw ValidationException.of("idPagamentoGateway", "O pagamento não pertence a este pedido (back)");

        Pagamento vigente = pedido.getPagamentos().stream().filter(Pagamento::isVigente).findFirst()
                .orElseThrow(() -> new ConflitoException("Este pedido não tem um pagamento vigente."));
        if (vigente.getGatewayTransacaoId() == null) {
            if (pagamentos.porGateway(idPagamentoGateway) != null)
                throw new ConflitoException("Esta transação já pertence a outra tentativa de pagamento.");
            vigente.setGatewayTransacaoId(idPagamentoGateway);
        } else if (!idPagamentoGateway.equals(vigente.getGatewayTransacaoId())) {
            throw new ConflitoException("O pagamento vigente já possui outra transação.");
        }
        // O método do pedido também vale quando o gateway recebe saldo em conta.
        aplicarStatus(vigente, atual);
        return vigente;
    }

    private Pedido pedidoDoUsuarioComBloqueio(Long idUsuario, Long idPedido) {
        Pedido pedido = pedidos.doUsuarioComBloqueio(idPedido, idUsuario);
        if (pedido == null)
            throw new ResourceNotFoundException("Pedido não encontrado.");
        return pedido;
    }

    // Pedido PAGO (origem INTEGRACAO), reservas confirmadas e baixa do físico (#23, RF14)
    private void aprovado(Pagamento pagamento) {
        Pedido pedido = pagamento.getPedido();
        if (pedido.getStatus() != StatusPedido.PENDENTE)
            return;
        pedidoService.mudarSemAutor(pedido, StatusPedido.PAGO, OrigemRegistro.INTEGRACAO,
                "Pagamento aprovado no Mercado Pago");
        if (pedido.getCarrinho() != null)
            reservas.confirmar(pedido.getCarrinho().getItens());
    }

    @Override
    @Transactional
    public void webhook(String gatewayTransacaoId) {
        if (gatewayTransacaoId == null)
            return;
        Pagamento pagamento = pagamentos.porGateway(gatewayTransacaoId);
        if (pagamento == null) {
            LOG.warnf("Webhook do Mercado Pago para pagamento desconhecido: %s", gatewayTransacaoId);
            return;
        }
        pedidos.findById(pagamento.getPedido().getId(), LockModeType.PESSIMISTIC_WRITE);
        pagamentos.getEntityManager().refresh(pagamento);
        aplicarStatus(pagamento, consultarGateway(gatewayTransacaoId, false));
    }

    private PagamentoGateway consultarGateway(String gatewayTransacaoId, boolean sincronizacao) {
        try {
            return gateway.consultar(gatewayTransacaoId);
        } catch (ProcessingException | WebApplicationException e) {
            if (sincronizacao && e instanceof WebApplicationException resposta
                    && resposta.getResponse().getStatus() == 404)
                throw ValidationException.of("idPagamentoGateway", "Pagamento não encontrado no Mercado Pago (back)");
            LOG.errorf("Falha de integração ao consultar o pagamento %s: %s", gatewayTransacaoId, e.getMessage());
            throw new ServicoExternoIndisponivelException("Mercado Pago fora do ar.", e);
        }
    }

    private void aplicarStatus(Pagamento pagamento, PagamentoGateway atual) {
        StatusPagamento novo = status(atual.status());
        if (novo == pagamento.getStatus() || pagamento.getStatus() != StatusPagamento.PENDENTE)
            return;
        pagamento.setStatus(novo);
        if (novo == StatusPagamento.APROVADO)
            aprovado(pagamento);
    }

    @Override
    @Transactional
    public List<Pagamento> doPedido(Long idPedido) {
        Pedido pedido = pedidos.findById(idPedido);
        if (pedido == null)
            throw new ResourceNotFoundException("Pedido não encontrado.");
        return pedido.getPagamentos();
    }

    @Override
    public Pagamento buscar(Long id) {
        Pagamento p = pagamentos.findById(id);
        if (p == null)
            throw new ResourceNotFoundException("Pagamento não encontrado.");
        return p;
    }

    private static String corpoDoErro(Exception e) {
        if (!(e instanceof WebApplicationException w) || w.getResponse() == null || !w.getResponse().hasEntity())
            return "";
        try {
            return w.getResponse().readEntity(String.class);
        } catch (RuntimeException ignorada) {
            return "";
        }
    }
}
