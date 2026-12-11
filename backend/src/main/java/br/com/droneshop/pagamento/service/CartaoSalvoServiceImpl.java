package br.com.droneshop.pagamento.service;

import java.time.YearMonth;
import java.util.List;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.logging.Logger;

import br.com.droneshop.exception.ResourceNotFoundException;
import br.com.droneshop.exception.ServicoExternoIndisponivelException;
import br.com.droneshop.exception.ValidationException;
import br.com.droneshop.identidade.model.PerfilCliente;
import br.com.droneshop.identidade.model.TipoPessoa;
import br.com.droneshop.identidade.repository.PerfilClienteRepository;
import br.com.droneshop.pagamento.client.AsaasClient;
import br.com.droneshop.pagamento.client.AsaasClient.CartaoGateway;
import br.com.droneshop.pagamento.client.AsaasClient.ClienteGateway;
import br.com.droneshop.pagamento.client.AsaasClient.NovoCliente;
import br.com.droneshop.pagamento.client.AsaasClient.Tokenizacao;
import br.com.droneshop.pagamento.dto.CartaoSalvoRequestDTO;
import br.com.droneshop.pagamento.dto.PagamentoCheckoutRequestDTO.Cartao;
import br.com.droneshop.pagamento.dto.PagamentoCheckoutRequestDTO.Titular;
import br.com.droneshop.pagamento.model.CartaoSalvo;
import br.com.droneshop.pagamento.repository.CartaoSalvoRepository;
import br.com.droneshop.util.Documentos;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response.Status;

/** Cartões salvos só pelo token do gateway (RF24, RN11). */
@ApplicationScoped
public class CartaoSalvoServiceImpl implements CartaoSalvoService {

    private static final Logger LOG = Logger.getLogger(CartaoSalvoServiceImpl.class);

    @Inject
    @RestClient
    AsaasClient gateway;

    @Inject
    CartaoSalvoRepository cartoes;

    @Inject
    PerfilClienteRepository clientes;

    @Override
    public List<CartaoSalvo> listar(Long idUsuario) {
        return cartoes.doUsuario(idUsuario);
    }

    @Override
    // Preserva o id do cliente no Asaas se a tokenização falhar.
    @Transactional(dontRollbackOn = {ValidationException.class, ServicoExternoIndisponivelException.class})
    public CartaoSalvo salvar(Long idUsuario, CartaoSalvoRequestDTO dto, String ipCliente) {
        validarValidade(dto.cartao());
        String documento = validarCpfTitular(dto.titular());
        PerfilCliente cliente = clientes.porUsuario(idUsuario);
        bloquearPerfil(cliente);
        registrarDocumentoNoPerfil(cliente, documento);
        String idCliente = clienteNoGateway(cliente, documento);
        Tokenizacao dados = new Tokenizacao(idCliente, ipCliente, cartaoGateway(dto.cartao()),
                titularGateway(cliente, dto.cartao(), dto.titular()));

        CartaoGateway resposta;
        try {
            resposta = gateway.tokenizar(dados);
        } catch (WebApplicationException e) {
            if (e.getResponse().getStatus() == 400) {
                e.getResponse().close();
                throw ValidationException.of("cartao", "Cartão recusado (back)");
            }
            throw erroDeIntegracao(cliente, e);
        } catch (ProcessingException e) {
            throw erroDeIntegracao(cliente, e);
        }
        CartaoSalvo salvo = salvarToken(cliente, idUsuario, dto.cartao(), resposta, documento, idCliente);
        if (salvo == null)
            throw erroDeIntegracao(cliente, null);
        return salvo;
    }

    static void validarValidade(Cartao cartao) {
        YearMonth validade = YearMonth.of(Integer.parseInt(cartao.anoValidade()),
                Integer.parseInt(cartao.mesValidade()));
        if (validade.isBefore(YearMonth.now()))
            throw ValidationException.of("cartao.anoValidade", "Cartão vencido (back)");
    }

    static String validarCpfTitular(Titular titular) {
        if (!Documentos.cpfValido(titular.cpf()))
            throw ValidationException.of("titular.cpf", "CPF do titular inválido (back)");
        return titular.cpf();
    }

    static AsaasClient.Cartao cartaoGateway(Cartao cartao) {
        return new AsaasClient.Cartao(cartao.titular(), cartao.numero(), cartao.mesValidade(), cartao.anoValidade(),
                cartao.cvv());
    }

    static AsaasClient.Titular titularGateway(PerfilCliente cliente, Cartao cartao, Titular titular) {
        return new AsaasClient.Titular(cartao.titular(), cliente.getUsuario().getEmail(), titular.cpf(), titular.cep(),
                titular.numeroEndereco(), titular.telefone());
    }

    void bloquearPerfil(PerfilCliente cliente) {
        clientes.getEntityManager().refresh(cliente, LockModeType.PESSIMISTIC_WRITE);
    }

    void registrarDocumentoNoPerfil(PerfilCliente cliente, String documento) {
        clientes.bloquearDocumento(documento);
        if (cliente.getDocumento() == null && !clientes.documentoEmUso(documento)) {
            cliente.setDocumento(documento);
            cliente.setTipoPessoa(documento.length() == 14 ? TipoPessoa.PJ : TipoPessoa.PF);
            cliente.setIdClienteGateway(null);
        }
    }

    String clienteNoGateway(PerfilCliente cliente, String documento) {
        boolean documentoDoPerfil = documento.equals(cliente.getDocumento());
        if (documentoDoPerfil && cliente.getIdClienteGateway() != null)
            return cliente.getIdClienteGateway();

        ClienteGateway resposta;
        try {
            var encontrados = gateway.listarClientes(documento, 1);
            if (encontrados == null || encontrados.data() == null)
                throw erroDeIntegracao(cliente, null);
            resposta = encontrados.data().isEmpty()
                    ? gateway.criarCliente(new NovoCliente(cliente.getNome(), documento, cliente.getUsuario().getEmail()))
                    : encontrados.data().getFirst();
        } catch (ProcessingException | WebApplicationException e) {
            throw erroDeIntegracao(cliente, e);
        }
        if (resposta == null || resposta.id() == null || resposta.id().isBlank())
            throw erroDeIntegracao(cliente, null);

        if (documentoDoPerfil)
            cliente.setIdClienteGateway(resposta.id());
        return resposta.id();
    }

    CartaoSalvo salvarToken(PerfilCliente cliente, Long idUsuario, Cartao dados, CartaoGateway resposta,
            String documento, String idClienteGateway) {
        if (resposta == null || resposta.creditCardToken() == null || resposta.creditCardToken().isBlank()
                || resposta.creditCardNumber() == null || !resposta.creditCardNumber().matches("[0-9]{4}"))
            return null;

        CartaoSalvo cartao = new CartaoSalvo();
        cartao.setCliente(cliente);
        cartao.setTokenGateway(resposta.creditCardToken());
        cartao.setDocumentoPagador(documento);
        cartao.setIdClienteGateway(idClienteGateway);
        cartao.setUltimosDigitos(resposta.creditCardNumber());
        cartao.setBandeira(resposta.creditCardBrand());
        cartao.setValidade(dados.mesValidade() + "/" + dados.anoValidade().substring(2));
        cartao.setAtivo(true);
        cartao.setPrincipal(cartoes.doUsuario(idUsuario).isEmpty());
        cartoes.persist(cartao);
        return cartao;
    }

    private static ServicoExternoIndisponivelException erroDeIntegracao(PerfilCliente cliente, RuntimeException erro) {
        Status status = Status.SERVICE_UNAVAILABLE;
        if (erro instanceof WebApplicationException e) {
            try (var resposta = e.getResponse()) {
                if (resposta.getStatus() >= 500)
                    status = Status.BAD_GATEWAY;
                LOG.errorf("Falha de integração com o Asaas (cliente %d): HTTP %d", cliente.getId(),
                        resposta.getStatus());
            }
        } else {
            LOG.errorf("Falha de integração com o Asaas (cliente %d): %s", cliente.getId(),
                    erro == null ? "resposta inválida" : erro.getClass().getSimpleName());
        }
        return new ServicoExternoIndisponivelException("O meio de pagamento está fora do ar. Tente de novo.", null,
                status);
    }

    private CartaoSalvo doUsuario(Long idUsuario, Long id) {
        CartaoSalvo c = cartoes.doUsuario(id, idUsuario);
        if (c == null)
            throw new ResourceNotFoundException("Cartão não encontrado.");
        return c;
    }

    // Pagamentos antigos apontam para o cartão: ele só sai da lista (D24)
    @Override
    @Transactional
    public void excluir(Long idUsuario, Long id) {
        CartaoSalvo c = doUsuario(idUsuario, id);
        c.setAtivo(false);
        if (c.isPrincipal()) {
            c.setPrincipal(false);
            cartoes.doUsuario(idUsuario).stream().filter(x -> !x.getId().equals(id)).findFirst()
                    .ifPresent(x -> x.setPrincipal(true));
        }
    }

    @Override
    @Transactional
    public void tornarPadrao(Long idUsuario, Long id) {
        CartaoSalvo c = doUsuario(idUsuario, id);
        cartoes.doUsuario(idUsuario).forEach(x -> x.setPrincipal(x.getId().equals(c.getId())));
    }
}
