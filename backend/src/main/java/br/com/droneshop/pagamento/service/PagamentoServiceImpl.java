package br.com.droneshop.pagamento.service;

import java.util.List;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.logging.Logger;

import br.com.droneshop.estoque.service.ReservaService;
import br.com.droneshop.exception.ConflitoException;
import br.com.droneshop.exception.ResourceNotFoundException;
import br.com.droneshop.exception.ServicoExternoIndisponivelException;
import br.com.droneshop.exception.ValidationException;
import br.com.droneshop.model.OrigemRegistro;
import br.com.droneshop.pagamento.client.AsaasClient;
import br.com.droneshop.pagamento.client.AsaasClient.Cartao;
import br.com.droneshop.pagamento.client.AsaasClient.ErrosGateway;
import br.com.droneshop.pagamento.client.AsaasClient.NovoPagamento;
import br.com.droneshop.pagamento.client.AsaasClient.PagamentoGateway;
import br.com.droneshop.pagamento.client.AsaasClient.PixGateway;
import br.com.droneshop.pagamento.client.AsaasClient.Titular;
import br.com.droneshop.pagamento.dto.PagamentoCheckoutRequestDTO;
import br.com.droneshop.pagamento.dto.PagamentoCheckoutResponseDTO;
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
import br.com.droneshop.util.Documentos;
import br.com.droneshop.util.Textos;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response.Status;

@ApplicationScoped
public class PagamentoServiceImpl implements PagamentoService {

    private static final Logger LOG = Logger.getLogger(PagamentoServiceImpl.class);

    @Inject
    @RestClient
    AsaasClient gateway;

    @Inject
    PagamentoRepository pagamentos;

    @Inject
    CartaoSalvoRepository cartoes;

    @Inject
    CartaoSalvoServiceImpl cartoesSalvos;

    @Inject
    PedidoRepository pedidos;

    @Inject
    PedidoService pedidoService;

    @Inject
    ReservaService reservas;

    @ConfigProperty(name = "aeria.asaas.simulacao")
    boolean simulacaoPix;

    @ConfigProperty(name = "aeria.pedido.prazo-pagamento-dias")
    int prazoPagamentoDias;

    @Override
    // Preserva o cliente do Asaas e a cobrança Pix já criada se a consulta do QR falhar.
    @Transactional(dontRollbackOn = ServicoExternoIndisponivelException.class)
    public PagamentoCheckoutResponseDTO checkout(Long idUsuario, Long idPedido, PagamentoCheckoutRequestDTO dto,
            String ipCliente) {
        Pedido pedido = pedidoDoUsuarioComBloqueio(idUsuario, idPedido);
        validarAguardandoPagamento(pedido);
        MetodoPagamento metodo = "PIX".equals(dto.metodo()) ? MetodoPagamento.PIX : MetodoPagamento.CARTAO;
        if (pedido.getMetodoPagamento() != metodo)
            throw ValidationException.of("metodo", "O meio de pagamento não corresponde ao do pedido (back)");

        boolean pix = metodo == MetodoPagamento.PIX;
        CartaoSalvo cartaoSalvo = pix ? null : validarCartao(pedido, idUsuario, dto);
        if (pix) {
            Pagamento vigente = pedido.getPagamentos().stream().filter(Pagamento::isVigente).findFirst().orElse(null);
            if (vigente != null && vigente.getMetodo() == MetodoPagamento.PIX
                    && vigente.getStatus() == StatusPagamento.PENDENTE
                    && vigente.getGatewayTransacaoId() != null && vigente.getGatewayTransacaoId().startsWith("pay_")) {
                PagamentoGateway atual = consultarGateway(idPedido, vigente.getGatewayTransacaoId());
                aplicarStatusAsaas(vigente, atual);
                return respostaCheckout(vigente, atual);
            }
        }

        var cliente = pedido.getCliente();
        cartoesSalvos.bloquearPerfil(cliente);
        String documento = pix ? documentoPix(dto.documentoPagador(), cliente.getDocumento())
                : cartaoSalvo == null ? CartaoSalvoServiceImpl.validarCpfTitular(dto.titular())
                        : cartaoSalvo.getDocumentoPagador();
        cartoesSalvos.registrarDocumentoNoPerfil(cliente, documento);
        String idCliente = cartaoSalvo == null ? cartoesSalvos.clienteNoGateway(cliente, documento)
                : cartaoSalvo.getIdClienteGateway();
        boolean parcelado = !pix && dto.parcelas() > 1;
        var dadosCartao = pix || cartaoSalvo != null ? null : dto.cartao();
        Cartao cartao = dadosCartao == null ? null : CartaoSalvoServiceImpl.cartaoGateway(dadosCartao);
        Titular titular = dadosCartao == null ? null
                : CartaoSalvoServiceImpl.titularGateway(pedido.getCliente(), dadosCartao, dto.titular());
        var vencimento = pedido.getDataCadastro().plusDays(prazoPagamentoDias).toLocalDate();
        NovoPagamento dados = new NovoPagamento(idCliente, pix ? "PIX" : "CREDIT_CARD",
                parcelado ? null : pedido.getValorTotal(), parcelado ? pedido.getValorTotal() : null,
                parcelado ? dto.parcelas() : null, vencimento, pix ? null : ipCliente, idPedido.toString(),
                cartao, titular, cartaoSalvo == null ? null : cartaoSalvo.getTokenGateway());

        PagamentoGateway resposta;
        try {
            resposta = gateway.criar(dados);
        } catch (WebApplicationException e) {
            if (e.getResponse().getStatus() != 400)
                throw erroDeIntegracao(idPedido, e);
            Pagamento recusado = registrarTentativa(pedido, metodo, null, cartaoSalvo, documento);
            recusado.setStatus(StatusPagamento.RECUSADO);
            return new PagamentoCheckoutResponseDTO(recusado.getStatus(), null, detalheRecusa(e), null, null, null);
        } catch (ProcessingException e) {
            throw erroDeIntegracao(idPedido, e);
        }
        if (resposta == null || resposta.id() == null || resposta.id().isBlank())
            throw erroDeIntegracao(idPedido, null);

        Pagamento pagamento = registrarTentativa(pedido, metodo, resposta.id(), cartaoSalvo, documento);
        aplicarStatusAsaas(pagamento, resposta);
        if (dadosCartao != null && Boolean.TRUE.equals(dto.salvarCartao())
                && pagamento.getStatus() == StatusPagamento.APROVADO) {
            pagamento.setCartao(cartoesSalvos.salvarToken(cliente, idUsuario, dadosCartao,
                    resposta.creditCard(), documento, idCliente));
        }
        return respostaCheckout(pagamento, resposta);
    }

    private static String documentoPix(String documentoInformado, String documentoPerfil) {
        String informado = Textos.nuloSeVazio(documentoInformado);
        String documento = informado == null ? documentoPerfil : Documentos.somenteDigitos(informado);
        if (documento == null)
            throw ValidationException.of("documentoPagador", "Informe o CPF ou CNPJ do pagador (back)");
        if (!Documentos.cpfValido(documento) && !Documentos.cnpjValido(documento))
            throw ValidationException.of("documentoPagador", "CPF ou CNPJ do pagador inválido (back)");
        return documento;
    }

    private static void validarAguardandoPagamento(Pedido pedido) {
        if (pedido.getStatus() != StatusPedido.PENDENTE
                || pedido.getPagamentos().stream().anyMatch(p -> p.getStatus() == StatusPagamento.APROVADO))
            throw new ConflitoException("Este pedido não está aguardando pagamento.");
    }

    private CartaoSalvo validarCartao(Pedido pedido, Long idUsuario, PagamentoCheckoutRequestDTO dto) {
        if (dto.parcelas() == null || pedido.getParcelas() == null || dto.parcelas() > pedido.getParcelas())
            throw ValidationException.of("parcelas", "Informe as parcelas dentro do limite do pedido (back)");
        if (dto.idCartaoSalvo() != null) {
            if (dto.cartao() != null)
                throw ValidationException.of("cartao", "Informe apenas um cartão (back)");
            CartaoSalvo cartao = cartoes.doUsuario(dto.idCartaoSalvo(), idUsuario);
            if (cartao == null)
                throw ValidationException.of("idCartaoSalvo", "Cartão não encontrado (back)");
            if (cartao.getDocumentoPagador() == null || cartao.getIdClienteGateway() == null)
                throw ValidationException.of("idCartaoSalvo", "Cadastre o cartão novamente para usá-lo (back)");
            return cartao;
        }
        if (dto.cartao() == null)
            throw ValidationException.of("cartao", "Informe o cartão (back)");
        if (dto.titular() == null)
            throw ValidationException.of("titular", "Informe os dados do titular (back)");

        CartaoSalvoServiceImpl.validarValidade(dto.cartao());
        return null;
    }

    private static String detalheRecusa(WebApplicationException e) {
        try (var resposta = e.getResponse()) {
            ErrosGateway erros = resposta.readEntity(ErrosGateway.class);
            if (erros != null && erros.errors() != null && !erros.errors().isEmpty())
                return erros.errors().getFirst().description();
        } catch (ProcessingException | IllegalStateException ignorada) {
            return "Pagamento recusado.";
        }
        return "Pagamento recusado.";
    }

    private static ServicoExternoIndisponivelException erroDeIntegracao(Long idPedido, RuntimeException erro) {
        Status status = Status.SERVICE_UNAVAILABLE;
        if (erro instanceof WebApplicationException e) {
            try (var resposta = e.getResponse()) {
                if (resposta.getStatus() >= 500)
                    status = Status.BAD_GATEWAY;
                LOG.errorf("Falha de integração com o Asaas (pedido %d): HTTP %d", idPedido, resposta.getStatus());
            }
        } else {
            LOG.errorf("Falha de integração com o Asaas (pedido %d): %s", idPedido,
                    erro == null ? "resposta inválida" : erro.getClass().getSimpleName());
        }
        return new ServicoExternoIndisponivelException("O meio de pagamento está fora do ar. Tente de novo.", null,
                status);
    }

    private Pagamento registrarTentativa(Pedido pedido, MetodoPagamento metodo, String idGateway, CartaoSalvo cartao,
            String documento) {
        pedido.setDocumentoPagador(documento);
        pedido.getPagamentos().forEach(p -> p.setVigente(false));
        Pagamento pagamento = new Pagamento();
        pagamento.setPedido(pedido);
        pagamento.setMetodo(metodo);
        pagamento.setValor(pedido.getValorTotal());
        pagamento.setVigente(true);
        pagamento.setGatewayTransacaoId(idGateway);
        pagamento.setDocumentoPagador(documento);
        pagamento.setCartao(cartao);
        pagamento.setStatus(StatusPagamento.PENDENTE);
        pagamentos.persist(pagamento);
        pedido.getPagamentos().add(pagamento);
        return pagamento;
    }

    private PagamentoCheckoutResponseDTO respostaCheckout(Pagamento pagamento, PagamentoGateway resposta) {
        PixGateway pix = null;
        if (pagamento.getMetodo() == MetodoPagamento.PIX && pagamento.getStatus() == StatusPagamento.PENDENTE) {
            Long idPedido = pagamento.getPedido().getId();
            try {
                pix = gateway.consultarPix(resposta.id());
            } catch (ProcessingException | WebApplicationException e) {
                throw erroDeIntegracao(idPedido, e);
            }
            if (pix == null || pix.payload() == null || pix.encodedImage() == null)
                throw erroDeIntegracao(idPedido, null);
        }
        return new PagamentoCheckoutResponseDTO(pagamento.getStatus(), resposta.id(), resposta.status(),
                pix == null ? null : pix.payload(), pix == null ? null : pix.encodedImage(), resposta.invoiceUrl());
    }

    @Override
    @Transactional
    public Pagamento sincronizar(Long idUsuario, Long idPedido, String idPagamentoGateway) {
        Pedido pedido = pedidoDoUsuarioComBloqueio(idUsuario, idPedido);
        PagamentoGateway atual = consultarGateway(idPedido, idPagamentoGateway);
        if (!idPedido.toString().equals(atual.externalReference()))
            throw ValidationException.of("idPagamentoGateway", "O pagamento não pertence a este pedido (back)");

        Pagamento vigente = pagamentoVigente(pedido);
        if (!idPagamentoGateway.equals(vigente.getGatewayTransacaoId()))
            throw new ConflitoException("O pagamento vigente já possui outra transação.");
        aplicarStatusAsaas(vigente, atual);
        return vigente;
    }

    @Override
    @Transactional
    public Pagamento simularPix(Long idUsuario, Long idPedido) {
        if (!simulacaoPix)
            throw new ResourceNotFoundException("Rota não encontrada.");

        Pedido pedido = pedidoDoUsuarioComBloqueio(idUsuario, idPedido);
        validarAguardandoPagamento(pedido);
        Pagamento vigente = pagamentoVigente(pedido);
        if (vigente.getMetodo() != MetodoPagamento.PIX || vigente.getStatus() != StatusPagamento.PENDENTE
                || vigente.getGatewayTransacaoId() == null)
            throw new ConflitoException("Este pedido não tem um Pix pendente.");

        try {
            gateway.confirmarPix(vigente.getGatewayTransacaoId());
        } catch (ProcessingException | WebApplicationException e) {
            throw erroDeIntegracao(idPedido, e);
        }
        return sincronizar(idUsuario, idPedido, vigente.getGatewayTransacaoId());
    }

    private static Pagamento pagamentoVigente(Pedido pedido) {
        return pedido.getPagamentos().stream().filter(Pagamento::isVigente).findFirst()
                .orElseThrow(() -> new ConflitoException("Este pedido não tem um pagamento vigente."));
    }

    private PagamentoGateway consultarGateway(Long idPedido, String idPagamentoGateway) {
        PagamentoGateway resposta;
        try {
            resposta = gateway.consultar(idPagamentoGateway);
        } catch (WebApplicationException e) {
            if (e.getResponse().getStatus() == 404) {
                e.getResponse().close();
                throw ValidationException.of("idPagamentoGateway", "Pagamento não encontrado no Asaas (back)");
            }
            throw erroDeIntegracao(idPedido, e);
        } catch (ProcessingException e) {
            throw erroDeIntegracao(idPedido, e);
        }
        if (resposta == null || !idPagamentoGateway.equals(resposta.id()))
            throw erroDeIntegracao(idPedido, null);
        return resposta;
    }

    private void aplicarStatusAsaas(Pagamento pagamento, PagamentoGateway atual) {
        StatusPagamento novo = switch (atual.status() == null ? "" : atual.status()) {
            case "CONFIRMED", "RECEIVED" -> StatusPagamento.APROVADO;
            case "REFUNDED" -> StatusPagamento.ESTORNADO;
            default -> StatusPagamento.PENDENTE;
        };
        aplicarStatus(pagamento, novo, "Pagamento aprovado no Asaas");
    }

    private Pedido pedidoDoUsuarioComBloqueio(Long idUsuario, Long idPedido) {
        Pedido pedido = pedidos.doUsuarioComBloqueio(idPedido, idUsuario);
        if (pedido == null)
            throw new ResourceNotFoundException("Pedido não encontrado.");
        return pedido;
    }

    @Override
    @Transactional
    public void webhook(String gatewayTransacaoId) {
        if (gatewayTransacaoId == null || gatewayTransacaoId.isBlank())
            return;
        Pagamento pagamento = pagamentos.porGateway(gatewayTransacaoId);
        if (pagamento == null) {
            LOG.warnf("Webhook do Asaas para pagamento desconhecido: %s", gatewayTransacaoId);
            return;
        }
        Pedido pedido = pedidos.porIdComBloqueio(pagamento.getPedido().getId());
        pedidos.getEntityManager().refresh(pedido);
        pagamentos.getEntityManager().refresh(pagamento);

        PagamentoGateway atual;
        try {
            atual = gateway.consultar(gatewayTransacaoId);
        } catch (ProcessingException | WebApplicationException e) {
            LOG.errorf("Falha de integração ao consultar o pagamento %s: %s", gatewayTransacaoId,
                    e.getClass().getSimpleName());
            throw new ServicoExternoIndisponivelException("Asaas fora do ar.", e);
        }
        if (atual == null || !gatewayTransacaoId.equals(atual.id()))
            throw new ServicoExternoIndisponivelException("Resposta inválida do Asaas.", null);
        aplicarStatusAsaas(pagamento, atual);
    }

    private void aplicarStatus(Pagamento pagamento, StatusPagamento novo, String motivo) {
        if (novo == pagamento.getStatus() || pagamento.getStatus() != StatusPagamento.PENDENTE)
            return;
        pagamento.setStatus(novo);
        Pedido pedido = pagamento.getPedido();
        if (novo != StatusPagamento.APROVADO || pedido.getStatus() != StatusPedido.PENDENTE)
            return;
        pedido.setDocumentoPagador(pagamento.getDocumentoPagador());
        pedidoService.mudarSemAutor(pedido, StatusPedido.PAGO, OrigemRegistro.INTEGRACAO, motivo);
        if (pedido.getCarrinho() != null)
            reservas.confirmar(pedido.getCarrinho().getItens());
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
}
