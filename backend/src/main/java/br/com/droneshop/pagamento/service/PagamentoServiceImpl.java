package br.com.droneshop.pagamento.service;

import java.util.List;
import java.util.UUID;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.logging.Logger;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import br.com.droneshop.estoque.service.ReservaService;
import br.com.droneshop.exception.ConflitoException;
import br.com.droneshop.exception.ResourceNotFoundException;
import br.com.droneshop.exception.ServicoExternoIndisponivelException;
import br.com.droneshop.exception.ValidationException;
import br.com.droneshop.identidade.model.TipoPessoa;
import br.com.droneshop.model.OrigemRegistro;
import br.com.droneshop.pagamento.client.MercadoPagoClient;
import br.com.droneshop.pagamento.client.MercadoPagoClient.DadosTransacao;
import br.com.droneshop.pagamento.client.MercadoPagoClient.EnderecoPagador;
import br.com.droneshop.pagamento.client.MercadoPagoClient.Identificacao;
import br.com.droneshop.pagamento.client.MercadoPagoClient.NovoPagamento;
import br.com.droneshop.pagamento.client.MercadoPagoClient.Pagador;
import br.com.droneshop.pagamento.client.MercadoPagoClient.PagamentoGateway;
import br.com.droneshop.pagamento.dto.CartaoSalvoRequestDTO;
import br.com.droneshop.pagamento.dto.PagamentoBrickRequestDTO;
import br.com.droneshop.pagamento.dto.PagamentoBrickResponseDTO;
import br.com.droneshop.pagamento.dto.PagamentoRequestDTO;
import br.com.droneshop.pagamento.model.CartaoSalvo;
import br.com.droneshop.pagamento.model.MetodoPagamento;
import br.com.droneshop.pagamento.model.Pagamento;
import br.com.droneshop.pagamento.model.StatusPagamento;
import br.com.droneshop.pagamento.repository.CartaoSalvoRepository;
import br.com.droneshop.pagamento.repository.PagamentoRepository;
import br.com.droneshop.pedido.model.EnderecoPedido;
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

    private static final int TENTATIVAS_GATEWAY = 3;

    private static final Logger LOG = Logger.getLogger(PagamentoServiceImpl.class);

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

    @Inject
    ObjectMapper json;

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
        Pedido pedido = pedidoDoUsuarioComBloqueio(idUsuario, idPedido);
        MetodoPagamento metodo = MetodoPagamento.valueOf(dto.idMetodo());
        if (metodo == null)
            throw ValidationException.of("idMetodo", "Método de pagamento inválido (back)");
        if (metodo == MetodoPagamento.FATURAMENTO_PJ && pedido.getCliente().getTipoPessoa() != TipoPessoa.PJ)
            throw ValidationException.of("idMetodo", "Faturamento só para pessoa jurídica (back)");
        // o desconto Pix entrou no total do pedido: pagar de outro jeito exigiria refazer o checkout
        if (pedido.getMetodoPagamento() == MetodoPagamento.PIX && metodo != MetodoPagamento.PIX)
            throw ValidationException.of("idMetodo", "O desconto Pix vale só para pagamento no Pix (back)");
        validarAguardandoPagamento(pedido);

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

        Pagador pagador = new Pagador(pedido.getCliente().getUsuario().getEmail(), null, null, null, null);
        PagamentoGateway resposta = criarNoGateway(pedido, new NovoPagamento(pedido.getValorTotal(),
                metodoNoGateway(metodo), token, null, metodo == MetodoPagamento.CARTAO ? pedido.getParcelas() : null,
                idPedido.toString(), "Pedido Aeria #" + idPedido, pagador));
        Pagamento pagamento = registrarTentativa(pedido, metodo, resposta.id(), cartao);

        if (metodo == MetodoPagamento.CARTAO && cartao == null && Boolean.TRUE.equals(dto.salvarCartao())
                && status(resposta.status()) == StatusPagamento.APROVADO && dto.ultimosDigitos() != null)
            cartoesService.salvar(idUsuario, new CartaoSalvoRequestDTO(token, dto.ultimosDigitos(), dto.bandeira(),
                    dto.validade(), null));
        aplicarStatus(pagamento, resposta);
        return pagamento;
    }

    @Override
    @Transactional
    public PagamentoBrickResponseDTO pagarComBrick(Long idUsuario, Long idPedido, PagamentoBrickRequestDTO dto) {
        Pedido pedido = pedidoDoUsuarioComBloqueio(idUsuario, idPedido);
        validarAguardandoPagamento(pedido);
        MetodoPagamento metodo = pedido.getMetodoPagamento();
        if (metodo == null || metodo == MetodoPagamento.FATURAMENTO_PJ)
            throw ValidationException.of("idMetodo", "Método de pagamento indisponível no Brick (back)");
        validarMetodoBrick(pedido, metodo, dto);

        boolean cartao = metodo == MetodoPagamento.CARTAO;
        PagamentoGateway resposta = criarNoGateway(pedido, new NovoPagamento(pedido.getValorTotal(),
                dto.paymentMethodId(), cartao ? dto.token() : null, cartao ? dto.issuerId() : null,
                cartao ? dto.installments() : null, idPedido.toString(), "Pedido Aeria #" + idPedido,
                pagadorBrick(pedido, metodo, dto.payer())));
        Pagamento pagamento = registrarTentativa(pedido, metodo, resposta.id(), null);
        aplicarStatus(pagamento, resposta);
        return respostaBrick(pagamento, resposta);
    }

    private static void validarAguardandoPagamento(Pedido pedido) {
        if (pedido.getStatus() != StatusPedido.PENDENTE
                || pedido.getPagamentos().stream().anyMatch(p -> p.getStatus() == StatusPagamento.APROVADO))
            throw new ConflitoException("Este pedido não está aguardando pagamento.");
    }

    private void validarMetodoBrick(Pedido pedido, MetodoPagamento metodo, PagamentoBrickRequestDTO dto) {
        String idMetodo = dto.paymentMethodId();
        boolean compativel = switch (metodo) {
            case PIX -> "pix".equals(idMetodo);
            case BOLETO -> "bolbradesco".equals(idMetodo)
                    || (!"pix".equals(idMetodo) && metodoEhDoTipo(pedido.getId(), idMetodo, "ticket"));
            case CARTAO -> !"pix".equals(idMetodo) && !"bolbradesco".equals(idMetodo)
                    && metodoEhDoTipo(pedido.getId(), idMetodo, "credit_card");
            case FATURAMENTO_PJ -> false;
        };
        if (!compativel)
            throw ValidationException.of("paymentMethodId", "O meio de pagamento não corresponde ao do pedido (back)");
        if (metodo == MetodoPagamento.CARTAO) {
            if (dto.token() == null || dto.token().isBlank())
                throw ValidationException.of("token", "Informe o cartão (back)");
            if (dto.installments() == null || pedido.getParcelas() == null
                    || dto.installments() < 1 || dto.installments() > pedido.getParcelas())
                throw ValidationException.of("installments", "Informe as parcelas dentro do limite do pedido (back)");
        }
    }

    private boolean metodoEhDoTipo(Long idPedido, String idMetodo, String tipo) {
        try {
            return gateway.listarMetodos().stream()
                    .anyMatch(m -> idMetodo.equals(m.id()) && tipo.equals(m.paymentTypeId()));
        } catch (ProcessingException | WebApplicationException e) {
            throw erroDeIntegracao(idPedido, e);
        }
    }

    private static Pagador pagadorBrick(Pedido pedido, MetodoPagamento metodo, PagamentoBrickRequestDTO.Pagador dto) {
        var documento = dto.identification();
        Identificacao identificacao = documento == null ? null : new Identificacao(documento.type(), documento.number());
        if (metodo != MetodoPagamento.BOLETO)
            return new Pagador(dto.email(), identificacao, null, null, null);

        EnderecoPedido entrega = pedido.getEnderecoEntrega();
        if (entrega == null)
            throw ValidationException.of("idMetodo", "O boleto exige endereço de entrega no pedido (back)");
        String destinatario = entrega.getDestinatario();
        if (destinatario == null || destinatario.isBlank())
            destinatario = pedido.getCliente().getNome();
        String[] nome = destinatario.strip().split("\\s+", 2);
        EnderecoPagador endereco = new EnderecoPagador(entrega.getCep(), entrega.getLogradouro(), entrega.getNumero(),
                entrega.getBairro(), entrega.getCidade(), entrega.getUf());
        // O boleto exige sobrenome; nome de uma palavra só repete o nome em vez de ir vazio
        return new Pagador(dto.email(), identificacao, nome[0], nome.length > 1 ? nome[1] : nome[0], endereco);
    }

    private PagamentoGateway criarNoGateway(Pedido pedido, NovoPagamento dados) {
        PagamentoGateway resposta = null;
        // O sandbox do Mercado Pago devolve 500 intermitente; a mesma chave de idempotência impede cobrança dupla
        String chave = UUID.randomUUID().toString();
        for (int tentativa = 1; resposta == null; tentativa++) {
            try {
                LOG.infof("Pagamento no gateway: pedido %d, método %s, tentativa %d", pedido.getId(),
                        dados.paymentMethodId(), tentativa);
                resposta = gateway.criar(chave, dados);
                if (resposta == null)
                    break;
            } catch (WebApplicationException e) {
                if (tentativa >= TENTATIVAS_GATEWAY || e.getResponse().getStatus() < 500)
                    throw erroDeIntegracao(pedido.getId(), e);
            } catch (ProcessingException e) {
                throw erroDeIntegracao(pedido.getId(), e);
            }
        }
        if (resposta == null || resposta.id() == null || resposta.id().isBlank())
            throw new ServicoExternoIndisponivelException("Mercado Pago não retornou o identificador do pagamento.", null);
        return resposta;
    }

    private ServicoExternoIndisponivelException erroDeIntegracao(Long idPedido, RuntimeException e) {
        LOG.errorf("Falha de integração com o Mercado Pago (pedido %d): %s", idPedido, corpoDoErro(e));
        return new ServicoExternoIndisponivelException("O meio de pagamento está fora do ar. Tente de novo.", e);
    }

    private Pagamento registrarTentativa(Pedido pedido, MetodoPagamento metodo, String idGateway, CartaoSalvo cartao) {
        pedido.getPagamentos().forEach(p -> p.setVigente(false));
        Pagamento pagamento = new Pagamento();
        pagamento.setPedido(pedido);
        pagamento.setMetodo(metodo);
        pagamento.setValor(pedido.getValorTotal());
        pagamento.setVigente(true);
        pagamento.setGatewayTransacaoId(idGateway);
        pagamento.setCartao(cartao);
        pagamento.setStatus(StatusPagamento.PENDENTE);
        pagamentos.persist(pagamento);
        pedido.getPagamentos().add(pagamento);
        return pagamento;
    }

    private static PagamentoBrickResponseDTO respostaBrick(Pagamento pagamento, PagamentoGateway resposta) {
        DadosTransacao pix = pagamento.getMetodo() == MetodoPagamento.PIX && resposta.pointOfInteraction() != null
                ? resposta.pointOfInteraction().transactionData() : null;
        boolean boleto = pagamento.getMetodo() == MetodoPagamento.BOLETO;
        String ticketUrl = pix != null ? pix.ticketUrl() : null;
        if (boleto && resposta.transactionDetails() != null)
            ticketUrl = resposta.transactionDetails().externalResourceUrl();
        return new PagamentoBrickResponseDTO(pagamento.getStatus(), resposta.id(), resposta.statusDetail(),
                pix == null ? null : pix.qrCode(), pix == null ? null : pix.qrCodeBase64(), ticketUrl,
                boleto && resposta.barcode() != null ? resposta.barcode().content() : null);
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

    private String corpoDoErro(Exception e) {
        if (!(e instanceof WebApplicationException w) || w.getResponse() == null)
            return e.getClass().getSimpleName();
        int statusHttp = w.getResponse().getStatus();
        try {
            JsonNode corpo = json.readTree(w.getResponse().readEntity(String.class));
            var diagnostico = json.createObjectNode().put("status", statusHttp);
            // Mensagens livres do gateway podem conter dados do pagador ou do cartão.
            String erro = corpo.path("error").asText();
            if (erro.matches("[a-z_]{1,40}"))
                diagnostico.put("error", erro);
            var causas = diagnostico.putArray("cause");
            for (JsonNode causa : corpo.path("cause")) {
                String codigo = causa.path("code").asText();
                if (codigo.matches("[0-9]{1,8}"))
                    causas.add(codigo);
            }
            return diagnostico.toString();
        } catch (JsonProcessingException | RuntimeException ignorada) {
            return "HTTP " + statusHttp;
        }
    }
}
