package br.com.droneshop.pedido.service;

import java.util.ArrayList;
import java.math.BigDecimal;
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
import br.com.droneshop.pedido.client.EtiquetaFreteClient.ItemCarrinho;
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

    // Limite do Melhor Envio para envio não comercial (erro E-CRT-0001); acima disso o carrinho recusa com 422
    private static final BigDecimal SEGURO_MAXIMO_NAO_COMERCIAL = new BigDecimal("1000.00");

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
        } catch (WebApplicationException e) {
            LOG.errorf("Falha ao emitir etiqueta de frete do pedido %d: HTTP %d %s", idPedido,
                    e.getResponse().getStatus(), e.getResponse().readEntity(String.class));
            throw e;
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

        String tag = "AERIA-PED-" + idPedido;
        var item = localizarNoCarrinho(pedido, tag);
        if (item.isPresent()) {
            ItemCarrinho existente = item.get();
            entrega.setIdEtiquetaFrete(existente.id().toString());
            registrarRastreio(entrega, existente.tracking());
            return "pending".equals(existente.status()) ? SituacaoCarrinho.CRIADO : SituacaoCarrinho.RETOMAR;
        }

        EtiquetaFreteClient.Remessa remessa = etiquetas.adicionar(carrinho(pedido, tag));
        if (remessa == null || remessa.id() == null)
            throw new IllegalStateException("O Melhor Envio não retornou o ID da etiqueta.");
        entrega.setIdEtiquetaFrete(remessa.id().toString());
        registrarRastreio(entrega, remessa.tracking());
        return SituacaoCarrinho.CRIADO;
    }

    private Optional<ItemCarrinho> localizarNoCarrinho(Pedido pedido, String tag) {
        List<ItemCarrinho> itens = new ArrayList<>();
        int ultimaPagina;
        int pagina = 1;
        do {
            var resultado = etiquetas.listarCarrinho(pagina++);
            itens.addAll(resultado.data());
            ultimaPagina = resultado.lastPage();
        } while (pagina <= ultimaPagina);

        var identificado = itens.stream()
                .filter(item -> item.id() != null && item.tags() != null)
                .filter(item -> item.tags().stream().anyMatch(etiqueta -> tag.equals(etiqueta.tag())))
                .findFirst();
        if (identificado.isPresent())
            return identificado;

        var endereco = pedido.getEnderecoEntrega();
        String cep = endereco == null ? null : Documentos.somenteDigitosOuNulo(endereco.getCep());
        if (cep == null)
            return Optional.empty();

        Integer servico = pedido.getEntrega().getIdServicoFrete();
        var candidatos = itens.stream()
                .filter(item -> item.id() != null && (item.tags() == null || item.tags().isEmpty()))
                .filter(item -> "pending".equals(item.status()) && item.service() != null
                        && servico.equals(item.service().id()))
                .filter(item -> item.to() != null && cep.equals(Documentos.somenteDigitos(item.to().postalCode())))
                .limit(2)
                .toList();
        return candidatos.size() == 1 ? Optional.of(candidatos.getFirst()) : Optional.empty();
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
        // A resposta mistura "generate_key" com uma chave por remessa
        if (geracoes == null || !geracoes.path(idEtiqueta.toString()).path("status").asBoolean())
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

    private EtiquetaFreteClient.Carrinho carrinho(Pedido pedido, String tag) {
        Map<Produto, Integer> itens = new LinkedHashMap<>();
        for (ItemPedido item : pedido.getItens())
            itens.merge(item.getProduto(), item.getQuantidade(), Integer::sum);
        List<EtiquetaFreteClient.Produto> produtos = pedido.getItens().stream()
                .map(item -> new EtiquetaFreteClient.Produto(item.getProduto().getNome(),
                        Integer.toString(item.getQuantidade()), item.getPrecoUnitarioCongelado().toPlainString()))
                .toList();
        var opcoes = new EtiquetaFreteClient.Opcoes(pedido.getValorProdutos().min(SEGURO_MAXIMO_NAO_COMERCIAL), false, false, false, true,
                List.of(new EtiquetaFreteClient.Tag(tag, null)));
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

        String telefone = Textos.nuloSeVazio(endereco.getTelefone());
        String documento = pedido.documentoDestinatario();
        boolean pessoaJuridica = pedido.getDocumentoPagador() == null ? cliente.getTipoPessoa() == TipoPessoa.PJ
                : documento.length() == 14;
        return endereco("destinatário", cliente.getNome(), telefone != null ? telefone : cliente.getTelefone(),
                cliente.getUsuario().getEmail(),
                documento, pessoaJuridica, null,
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
