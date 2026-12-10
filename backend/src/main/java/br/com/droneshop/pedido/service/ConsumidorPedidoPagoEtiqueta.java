package br.com.droneshop.pedido.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.reactive.messaging.Incoming;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.logging.Logger;

import br.com.droneshop.catalogo.model.Produto;
import br.com.droneshop.exception.ResourceNotFoundException;
import br.com.droneshop.identidade.model.PerfilCliente;
import br.com.droneshop.identidade.model.TipoPessoa;
import br.com.droneshop.pedido.client.EtiquetaFreteClient;
import br.com.droneshop.pedido.client.EtiquetaFreteClient.Endereco;
import br.com.droneshop.pedido.client.RemetenteConfig;
import br.com.droneshop.pedido.model.EnderecoPedido;
import br.com.droneshop.pedido.model.Entrega;
import br.com.droneshop.pedido.model.ItemPedido;
import br.com.droneshop.pedido.model.ModalidadeEntrega;
import br.com.droneshop.pedido.model.Pedido;
import br.com.droneshop.pedido.repository.PedidoRepository;
import br.com.droneshop.util.Documentos;
import br.com.droneshop.util.Textos;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.smallrye.reactive.messaging.annotations.Blocking;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.LockModeType;
import jakarta.ws.rs.WebApplicationException;

@ApplicationScoped
public class ConsumidorPedidoPagoEtiqueta {

    private static final Logger LOG = Logger.getLogger(ConsumidorPedidoPagoEtiqueta.class);

    private enum SituacaoCarrinho {
        PULAR, CRIADO, RETOMAR
    }

    @Inject
    PedidoRepository pedidos;

    @Inject
    @RestClient
    EtiquetaFreteClient etiquetas;

    @Inject
    RemetenteConfig remetente;

    @ConfigProperty(name = "aeria.frete.token")
    Optional<String> token;

    @ConfigProperty(name = "aeria.frete.user-agent")
    Optional<String> userAgent;

    @Incoming("pedido-pago-etiqueta")
    @Blocking
    void consumir(JsonObject payload) {
        Long idPedido = payload.mapTo(PedidoPagoMensagem.class).idPedido();
        if (token.filter(s -> !s.isBlank()).isEmpty() || userAgent.filter(s -> !s.isBlank()).isEmpty())
            return;

        try {
            SituacaoCarrinho situacao = QuarkusTransaction.requiringNew().call(() -> prepararCarrinho(idPedido));
            if (situacao == SituacaoCarrinho.PULAR)
                return;

            QuarkusTransaction.requiringNew().run(() -> comprar(idPedido, situacao == SituacaoCarrinho.RETOMAR));
            QuarkusTransaction.requiringNew().run(() -> gerarEImprimir(idPedido));
        } catch (RuntimeException e) {
            LOG.errorf("Falha ao emitir etiqueta de frete do pedido %d", idPedido);
            throw e;
        }
    }

    private Pedido pedidoComBloqueio(Long idPedido) {
        Pedido pedido = pedidos.find("id", idPedido).withLock(LockModeType.PESSIMISTIC_WRITE).firstResult();
        if (pedido == null)
            throw new ResourceNotFoundException("Pedido não encontrado.");
        return pedido;
    }

    private SituacaoCarrinho prepararCarrinho(Long idPedido) {
        Pedido pedido = pedidoComBloqueio(idPedido);
        Entrega entrega = pedido.getEntrega();
        if (entrega == null || entrega.getModalidade() == ModalidadeEntrega.RETIRADA_SHOWROOM
                || entrega.getIdServicoFrete() == null || Textos.nuloSeVazio(entrega.getUrlEtiquetaFrete()) != null)
            return SituacaoCarrinho.PULAR;
        if (Textos.nuloSeVazio(entrega.getIdEtiquetaFrete()) != null)
            return SituacaoCarrinho.RETOMAR;

        EtiquetaFreteClient.Remessa remessa = etiquetas.adicionar(carrinho(pedido));
        if (remessa == null || remessa.id() == null)
            throw new IllegalStateException("O Melhor Envio não retornou o ID da etiqueta.");
        entrega.setIdEtiquetaFrete(remessa.id().toString());
        registrarRastreio(entrega, remessa.tracking());
        return SituacaoCarrinho.CRIADO;
    }

    private void comprar(Long idPedido, boolean retomada) {
        Entrega entrega = pedidoComBloqueio(idPedido).getEntrega();
        if (Textos.nuloSeVazio(entrega.getUrlEtiquetaFrete()) != null)
            return;

        UUID idEtiqueta = UUID.fromString(entrega.getIdEtiquetaFrete());
        EtiquetaFreteClient.Checkout checkout;
        try {
            checkout = etiquetas.comprar(new EtiquetaFreteClient.Pedidos(List.of(idEtiqueta)));
        } catch (WebApplicationException e) {
            if (retomada && e.getResponse().getStatus() == 422)
                return;
            throw e;
        }

        if (checkout != null && checkout.purchase() != null && checkout.purchase().orders() != null) {
            checkout.purchase().orders().stream()
                    .filter(remessa -> idEtiqueta.equals(remessa.id()))
                    .findFirst()
                    .ifPresent(remessa -> registrarRastreio(entrega, remessa.tracking()));
        }
    }

    private void gerarEImprimir(Long idPedido) {
        Entrega entrega = pedidoComBloqueio(idPedido).getEntrega();
        if (Textos.nuloSeVazio(entrega.getUrlEtiquetaFrete()) != null)
            return;

        UUID idEtiqueta = UUID.fromString(entrega.getIdEtiquetaFrete());
        List<UUID> ordens = List.of(idEtiqueta);
        var geracoes = etiquetas.gerar(new EtiquetaFreteClient.Pedidos(ordens));
        var geracao = geracoes == null ? null : geracoes.get(idEtiqueta);
        if (geracao == null || !geracao.status())
            throw new IllegalStateException("O Melhor Envio não confirmou a geração da etiqueta.");

        var etiqueta = etiquetas.imprimir(new EtiquetaFreteClient.Impressao("public", ordens));
        if (etiqueta == null || Textos.nuloSeVazio(etiqueta.url()) == null)
            throw new IllegalStateException("O Melhor Envio não retornou a URL da etiqueta.");
        entrega.setUrlEtiquetaFrete(etiqueta.url());
    }

    private static void registrarRastreio(Entrega entrega, String rastreio) {
        if (Textos.nuloSeVazio(entrega.getCodigoRastreio()) == null && Textos.nuloSeVazio(rastreio) != null)
            entrega.setCodigoRastreio(rastreio);
    }

    private EtiquetaFreteClient.Carrinho carrinho(Pedido pedido) {
        Map<Produto, Integer> itens = new LinkedHashMap<>();
        for (ItemPedido item : pedido.getItens())
            itens.merge(item.getProduto(), item.getQuantidade(), Integer::sum);
        List<EtiquetaFreteClient.Produto> produtos = pedido.getItens().stream()
                .map(item -> new EtiquetaFreteClient.Produto(item.getProduto().getNome(),
                        Integer.toString(item.getQuantidade()), item.getPrecoUnitarioCongelado().toPlainString()))
                .toList();
        var opcoes = new EtiquetaFreteClient.Opcoes(pedido.getValorProdutos(), false, false, false, true);
        return new EtiquetaFreteClient.Carrinho(pedido.getEntrega().getIdServicoFrete(), enderecoRemetente(),
                enderecoDestinatario(pedido), produtos, List.of(FreteServiceImpl.pacote(itens)), opcoes);
    }

    private Endereco enderecoRemetente() {
        return endereco("remetente", remetente.nome().orElse(null), remetente.telefone().orElse(null),
                remetente.email().orElse(null), remetente.cnpj().orElse(null), true, "",
                remetente.endereco().orElse(null), remetente.complemento().orElse(null),
                remetente.numero().orElse(null), remetente.bairro().orElse(null), remetente.cidade().orElse(null),
                remetente.uf().orElse(null), remetente.cep().orElse(null));
    }

    private static Endereco enderecoDestinatario(Pedido pedido) {
        PerfilCliente cliente = pedido.getCliente();
        EnderecoPedido endereco = pedido.getEnderecoEntrega();
        if (endereco == null)
            throw new IllegalStateException("O pedido não tem endereço de entrega.");

        return endereco("destinatário", cliente.getNome(), cliente.getTelefone(), cliente.getUsuario().getEmail(),
                cliente.getDocumento(), cliente.getTipoPessoa() == TipoPessoa.PJ, null,
                endereco.getLogradouro(), endereco.getComplemento(), endereco.getNumero(),
                endereco.getBairro(), endereco.getCidade(), endereco.getUf(), endereco.getCep());
    }

    private static Endereco endereco(String titular, String nome, String telefone, String email, String documento,
            boolean pessoaJuridica, String inscricaoEstadual, String logradouro, String complemento, String numero,
            String bairro, String cidade, String uf, String cep) {
        String documentoObrigatorio = exigir(documento, titular, pessoaJuridica ? "CNPJ" : "CPF");
        String cepDigitos = Documentos.somenteDigitos(cep);
        return new Endereco(exigir(nome, titular, "nome"), Textos.nuloSeVazio(telefone), Textos.nuloSeVazio(email),
                pessoaJuridica ? null : documentoObrigatorio, pessoaJuridica ? documentoObrigatorio : null,
                inscricaoEstadual, exigir(logradouro, titular, "logradouro"), Textos.nuloSeVazio(complemento),
                exigir(numero, titular, "número"), exigir(bairro, titular, "bairro"), exigir(cidade, titular, "cidade"),
                exigir(uf, titular, "UF"), "BR", exigir(cepDigitos, titular, "CEP"));
    }

    private static String exigir(String valor, String titular, String campo) {
        if (Textos.nuloSeVazio(valor) == null)
            throw new IllegalStateException("Campo obrigatório do " + titular + " para emitir etiqueta: " + campo);
        return valor;
    }
}
