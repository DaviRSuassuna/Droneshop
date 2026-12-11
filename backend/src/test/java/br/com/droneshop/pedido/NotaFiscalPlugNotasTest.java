package br.com.droneshop.pedido;

import static br.com.droneshop.testes.Api.como;
import static br.com.droneshop.testes.Api.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.reactive.messaging.Message;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import br.com.droneshop.pedido.service.PedidoEntregueMensagem;
import br.com.droneshop.pedido.service.PedidoPagoMensagem;
import br.com.droneshop.testes.Dados;
import br.com.droneshop.testes.Fixtures;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import io.smallrye.reactive.messaging.memory.InMemoryConnector;
import io.smallrye.reactive.messaging.rabbitmq.OutgoingRabbitMQMetadata;
import io.vertx.core.json.JsonObject;
import jakarta.enterprise.inject.Any;
import jakarta.inject.Inject;

@QuarkusTest
@TestProfile(NotaFiscalPlugNotasTest.Perfil.class)
@Tag("nfe-plugnotas")
class NotaFiscalPlugNotasTest {

    private static final String NCM = "88062100";
    private static final String NOTIFICACOES_NFE =
            "items.findAll { it.template.codigo == 'NOTA_FISCAL_DISPONIVEL' }";

    public static class Perfil implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("aeria.nfe.provedor", "plugnotas", "aeria.plugnotas.token", "plugnotas-falso",
                    "quarkus.rest-client.plugnotas.url",
                    "http://localhost:${quarkus.http.test-port:8081}/plugnotas-falso",
                    "aeria.nfe.emitente-cnpj", "12345678000195",
                    "aeria.nfe.emitente-uf", "SP",
                    "aeria.nfe.arquivos-locais", "true",
                    "aeria.nfe.ncm", NCM);
        }
    }

    @Inject
    @Any
    InMemoryConnector connector;

    @Inject
    MockMailbox caixaPostal;

    @ConfigProperty(name = "aeria.loja.url")
    String urlLoja;

    @ParameterizedTest
    @CsvSource({ "SP, 3550308, 01001000, 5102", "TO, 1721000, 77001002, 6102" })
    void emiteNotaDoPixPelaFilaUmaUnicaVez(String uf, int ibge, String cep, String cfop) throws Exception {
        var cliente = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(100.0, 5).id();
        long pedido = Fixtures.pedidoPagoComPix(cliente, produto, cep, Dados.idMunicipio(uf, ibge));
        int antes = PlugNotasFalso.emissoes();

        emitirPelaFila(pedido);

        assertEquals(antes + 1, PlugNotasFalso.emissoes());
        var corpo = PlugNotasFalso.ultimaEmissao().corpo();
        assertTrue(corpo.isArray());
        assertEquals(1, corpo.size());
        assertEquals("AERIA-PED-" + pedido, corpo.at("/0/idIntegracao").asText());
        assertEquals(uf, corpo.at("/0/destinatario/endereco/estado").asText());
        assertEquals(Integer.toString(ibge), corpo.at("/0/destinatario/endereco/codigoCidade").asText());
        assertEquals(NCM, corpo.at("/0/itens/0/ncm").asText());
        assertEquals(cfop, corpo.at("/0/itens/0/cfop").asText());
        assertEquals("102", corpo.at("/0/itens/0/tributos/icms/cst").asText());
        assertEquals("17", corpo.at("/0/pagamentos/0/meio").asText());
        int idNota = notas(pedido).body("$", hasSize(1)).body("[0].tipoOrigem.nome", equalTo("VENDA"))
                .body("[0].situacao.nome", equalTo("PROCESSANDO")).body("[0].numero", nullValue())
                .body("[0].chaveAcesso", nullValue()).extract().path("[0].id");

        emitirPelaFila(pedido);

        assertEquals(antes + 1, PlugNotasFalso.emissoes());
        notas(pedido).body("$", hasSize(1)).body("[0].id", equalTo(idNota));
    }

    @Test
    void enviaDocumentoCongeladoDoPedidoAoPlugNotas() throws Exception {
        var cliente = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(100.0, 5).id();
        long pedido = Fixtures.pedidoPendente(cliente, produto, 1, Fixtures.CARTAO);
        var pagamento = Fixtures.pagamentoComCartao("Cliente Teste");
        Object documento = ((Map<?, ?>) pagamento.get("titular")).get("cpf");
        como(cliente.token()).contentType(ContentType.JSON).body(pagamento)
                .when().post("/pedidos/{id}/pagamentos/checkout", pedido)
                .then().statusCode(200).body("status.nome", equalTo("APROVADO"));

        emitirPelaFila(pedido);

        assertEquals(documento, PlugNotasFalso.ultimaEmissao().corpo().at("/0/destinatario/cpfCnpj").asText());
    }

    @Test
    void enviaONcmDoProdutoAoPlugNotas() throws Exception {
        String ncmProduto = "85076000";
        String sufixo = Dados.sufixo();
        var dto = Fixtures.acessorio("Bateria " + sufixo, Fixtures.arvore(),
                Fixtures.dadosComerciais("AC-" + sufixo, 100.0, 5));
        dto.put("ncm", ncmProduto);
        long produto = given().contentType(ContentType.JSON).body(dto)
                .when().post("/acessorios").then().statusCode(200)
                .extract().jsonPath().getLong("id");
        long pedido = Fixtures.pedidoPagoComPix(Fixtures.novoCliente(), produto, "01001000",
                Dados.idMunicipio("SP", 3550308));

        emitirPelaFila(pedido);

        var corpo = PlugNotasFalso.ultimaEmissao().corpo();
        assertEquals("AERIA-PED-" + pedido, corpo.at("/0/idIntegracao").asText());
        assertEquals(ncmProduto, corpo.at("/0/itens/0/ncm").asText());
    }

    @Test
    void abateDoFreteODescontoPixQuandoOCupomCobreOsProdutos() throws Exception {
        var cliente = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(100.0, 5).id();
        String codigo = (String) CriacaoPedidoResourceTest.cupom(100, 1)[1];
        long pedido = Fixtures.pedidoPagoComPix(cliente, produto, "01001000", Dados.idMunicipio("SP", 3550308), codigo);
        var pedidoApi = como(cliente.token()).when().get("/conta/pedidos/{id}", pedido).then().statusCode(200)
                .extract().jsonPath();
        BigDecimal totalPago = new BigDecimal(pedidoApi.getString("valorTotal"));
        BigDecimal freteOriginal = new BigDecimal(pedidoApi.getString("valorFrete"));
        assertTrue(totalPago.signum() > 0 && totalPago.compareTo(freteOriginal) < 0);

        emitirPelaFila(pedido);

        var nota = PlugNotasFalso.ultimaEmissao().corpo().get(0);
        var item = nota.at("/itens/0");
        assertEquals(0, item.get("valor").decimalValue().compareTo(new BigDecimal("100.00")));
        assertEquals(0, item.get("valorDesconto").decimalValue().compareTo(item.get("valor").decimalValue()));
        assertEquals(0, item.get("valorFrete").decimalValue().compareTo(totalPago));
        assertEquals(0, nota.at("/pagamentos/0/valor").decimalValue().compareTo(totalPago));
    }

    @Test
    void rotinaAutorizaNotaDoPlugNotasEDisponibilizaArquivosComDadosDoPedido() throws Exception {
        var cliente = Fixtures.novoCliente();
        String sufixo = Dados.sufixo();
        String nomeProduto = "Bateria portátil " + sufixo;
        var produto = Fixtures.acessorio(nomeProduto, Fixtures.arvore(),
                Fixtures.dadosComerciais("AC-" + sufixo, 100.0, 5));
        long idProduto = given().contentType(ContentType.JSON).body(produto)
                .when().post("/acessorios").then().statusCode(200)
                .extract().jsonPath().getLong("id");
        long pedido = Fixtures.pedidoPagoComPix(cliente, idProduto, "77001002", Dados.idMunicipio("TO", 1721000));
        var pedidoApi = como(cliente.token()).when().get("/conta/pedidos/{id}", pedido).then().statusCode(200)
                .extract().jsonPath();
        BigDecimal produtos = new BigDecimal(pedidoApi.getString("valorProdutos"));
        BigDecimal frete = new BigDecimal(pedidoApi.getString("valorFrete"));
        BigDecimal desconto = new BigDecimal(pedidoApi.getString("valorDesconto"));
        BigDecimal total = new BigDecimal(pedidoApi.getString("valorTotal"));
        assertTrue(desconto.signum() > 0);
        assertEquals(0, total.compareTo(produtos.add(frete).subtract(desconto)));
        String idExterno = emitirPelaFila(pedido);
        var nota = notas(pedido).body("[0].situacao.nome", equalTo("PROCESSANDO")).extract().jsonPath();
        String danfe = nota.getString("[0].danfeUrl");
        String xml = nota.getString("[0].xmlUrl");
        como(cliente.token()).when().get(danfe).then().statusCode(409);
        como(cliente.token()).when().get(xml).then().statusCode(409);

        PlugNotasFalso.definirStatus(idExterno, PlugNotasFalso.Status.CONCLUIDO);
        consultarNotas();

        String dataEmissao = notas(pedido).body("[0].situacao.nome", equalTo("AUTORIZADA"))
                .body("[0].numero", equalTo(PlugNotasFalso.NUMERO))
                .body("[0].serie", equalTo(PlugNotasFalso.SERIE))
                .body("[0].chaveAcesso", equalTo(PlugNotasFalso.chave(idExterno)))
                .extract().path("[0].dataEmissao");
        assertEquals(LocalDateTime.of(2026, 12, 10, 0, 0), LocalDateTime.parse(dataEmissao));
        byte[] pdf = como(cliente.token()).when().get(danfe).then().statusCode(200)
                .contentType("application/pdf").extract().asByteArray();
        try (var documento = Loader.loadPDF(pdf)) {
            String textoDanfe = new PDFTextStripper().getText(documento).replaceAll("\\s+", " ");
            var moeda = NumberFormat.getNumberInstance(Locale.forLanguageTag("pt-BR"));
            moeda.setMinimumFractionDigits(2);
            moeda.setMaximumFractionDigits(2);
            String chaveFormatada = PlugNotasFalso.chave(idExterno).replaceAll("([0-9]{4})(?=[0-9])", "$1 ");
            assertTrue(textoDanfe.contains(nomeProduto));
            assertTrue(textoDanfe.contains(chaveFormatada));
            // emitente em SP (aeria.nfe.emitente-uf do teste) e destino em TO: operação interestadual
            assertTrue(textoDanfe.contains("CFOP 6102"));
            assertTrue(textoDanfe.contains("VALOR TOTAL DOS PRODUTOS " + moeda.format(produtos)));
            assertTrue(textoDanfe.contains("VALOR DO FRETE " + moeda.format(frete)));
            assertTrue(textoDanfe.contains("DESCONTO " + moeda.format(desconto)));
            assertTrue(textoDanfe.contains("VALOR TOTAL DA NOTA " + moeda.format(total)));
            assertTrue(textoDanfe.contains("Desconto aplicado: Pix"));
            assertTrue(textoDanfe.contains("sem valor fiscal"));
        }
        byte[] xmlBaixado = como(cliente.token()).when().get(xml).then().statusCode(200)
                .contentType("application/xml").extract().asByteArray();
        String textoXml = new String(xmlBaixado, StandardCharsets.UTF_8);
        assertTrue(textoXml.contains("<xProd>" + nomeProduto + "</xProd>"));
        assertTrue(textoXml.contains("Id=\"NFe" + PlugNotasFalso.chave(idExterno) + "\""));
    }

    @Test
    void reaproveitaNotaJaAceitaQuandoOPlugNotasRespondeDuplicidade() throws Exception {
        var cliente = Fixtures.novoCliente();
        long produto = Fixtures.criarAcessorio(100.0, 5).id();
        long pedido = Fixtures.pedidoPagoComPix(cliente, produto, "01001000", Dados.idMunicipio("SP", 3550308));
        String existente = "existente-" + pedido;
        PlugNotasFalso.jaEmitida("AERIA-PED-" + pedido, existente);
        int antes = PlugNotasFalso.emissoes();

        consumir("pedido-pago-nfe", new PedidoPagoMensagem(pedido));
        PlugNotasFalso.definirStatus(existente, PlugNotasFalso.Status.CONCLUIDO);
        consultarNotas();

        assertEquals(antes, PlugNotasFalso.emissoes());
        notas(pedido).body("$", hasSize(1)).body("[0].situacao.nome", equalTo("AUTORIZADA"))
                .body("[0].chaveAcesso", equalTo(PlugNotasFalso.chave(existente)));
    }

    @Test
    void rotinaRegistraRejeicaoDaNota() throws Exception {
        long pedido = pedidoPago(Fixtures.novoCliente());
        String idExterno = emitirPelaFila(pedido);

        PlugNotasFalso.definirStatus(idExterno, PlugNotasFalso.Status.REJEITADO);
        consultarNotas();

        notas(pedido).body("[0].situacao.nome", equalTo("REJEITADA"));
    }

    @Test
    void reemiteNotaRejeitadaEPreservaOHistoricoSemDuplicarNovaNota() throws Exception {
        long pedido = pedidoPago(Fixtures.novoCliente());
        String idExterno = emitirPelaFila(pedido);
        int idRejeitada = notas(pedido).extract().path("[0].id");
        PlugNotasFalso.definirStatus(idExterno, PlugNotasFalso.Status.REJEITADO);
        consultarNotas();
        int antes = PlugNotasFalso.emissoes();

        int idNova = given().when().post("/pedidos/{id}/nota-fiscal", pedido).then().statusCode(200)
                .body("tipoOrigem.nome", equalTo("VENDA")).body("situacao.nome", equalTo("PROCESSANDO"))
                .extract().path("id");

        var novaEmissao = PlugNotasFalso.ultimaEmissao();
        assertEquals(antes + 1, PlugNotasFalso.emissoes());
        assertEquals("AERIA-PED-" + pedido + "-2", novaEmissao.corpo().at("/0/idIntegracao").asText());
        notas(pedido).body("$", hasSize(2)).body("[0].id", equalTo(idRejeitada))
                .body("[0].situacao.nome", equalTo("REJEITADA")).body("[1].id", equalTo(idNova))
                .body("[1].situacao.nome", equalTo("PROCESSANDO"));

        given().when().post("/pedidos/{id}/nota-fiscal", pedido).then().statusCode(409);
        PlugNotasFalso.definirStatus(novaEmissao.id(), PlugNotasFalso.Status.CONCLUIDO);
        consultarNotas();
        notas(pedido).body("[1].situacao.nome", equalTo("AUTORIZADA"));
        given().when().post("/pedidos/{id}/nota-fiscal", pedido).then().statusCode(409);

        assertEquals(antes + 1, PlugNotasFalso.emissoes());
        notas(pedido).body("$", hasSize(2));
    }

    @Test
    void entregaPublicaEventoEEnviaOLinkDaNotaAutorizada() throws Exception {
        var cliente = Fixtures.novoCliente();
        long pedido = pedidoPago(cliente);
        String idExterno = emitirPelaFila(pedido);
        PlugNotasFalso.definirStatus(idExterno, PlugNotasFalso.Status.CONCLUIDO);
        consultarNotas();

        entregarEConsumirEvento(pedido);

        verificarEmailDaNota(cliente, pedido);
    }

    private void verificarEmailDaNota(Fixtures.Cliente cliente, long pedido) {
        notificacoes(cliente).body(NOTIFICACOES_NFE, hasSize(1))
                .body(NOTIFICACOES_NFE + "[0].statusEnvio.nome", equalTo("ENVIADA"));
        var email = caixaPostal.getMessagesSentTo(cliente.email()).stream()
                .filter(enviado -> assunto(pedido).equals(enviado.getSubject()))
                .findFirst().orElseThrow();
        assertTrue(email.getHtml().contains("nº " + PlugNotasFalso.NUMERO));
        assertTrue(email.getHtml().contains("href=\"" + urlLoja + "/conta/pedidos/" + pedido + "\""));
        assertTrue(email.getAttachments().isEmpty());
    }

    @Test
    void enviaEmailQuandoNotaEmProcessamentoAutorizaDepoisDaEntrega() throws Exception {
        var cliente = Fixtures.novoCliente();
        long pedido = pedidoPago(cliente);
        String idExterno = emitirPelaFila(pedido);
        notas(pedido).body("[0].situacao.nome", equalTo("PROCESSANDO"));

        entregarEConsumirEvento(pedido);

        notificacoes(cliente).body(NOTIFICACOES_NFE, hasSize(0));
        assertTrue(caixaPostal.getMessagesSentTo(cliente.email()).stream()
                .noneMatch(enviado -> assunto(pedido).equals(enviado.getSubject())));

        PlugNotasFalso.definirStatus(idExterno, PlugNotasFalso.Status.CONCLUIDO);
        consultarNotas();

        notas(pedido).body("[0].situacao.nome", equalTo("AUTORIZADA"));
        consumirEventoEntrega(pedido, 2);
        verificarEmailDaNota(cliente, pedido);
    }

    private static long pedidoPago(Fixtures.Cliente cliente) {
        return Fixtures.pedidoPago(cliente, Fixtures.criarAcessorio(100.0, 5).id(), 1);
    }

    private static ValidatableResponse notas(long pedido) {
        return given().when().get("/pedidos/{id}/nota-fiscal", pedido).then().statusCode(200);
    }

    private static void consultarNotas() {
        given().when().post("/admin/rotinas/consultar-nfe").then().statusCode(200);
    }

    private static ValidatableResponse notificacoes(Fixtures.Cliente cliente) {
        return given().queryParam("destinatario", cliente.email()).queryParam("pageSize", 50)
                .when().get("/admin/notificacoes").then().statusCode(200);
    }

    private static String assunto(long pedido) {
        return "Nota fiscal do pedido AER-%06d disponível".formatted(pedido);
    }

    private String emitirPelaFila(long pedido) throws Exception {
        consumir("pedido-pago-nfe", new PedidoPagoMensagem(pedido));
        return PlugNotasFalso.ultimaEmissao().id();
    }

    private void entregarEConsumirEvento(long pedido) throws Exception {
        Fixtures.avancarAteEntregue(pedido);
        consumirEventoEntrega(pedido, 1);
    }

    private void consumirEventoEntrega(long pedido, int totalEsperado) throws Exception {
        var saida = connector.<PedidoEntregueMensagem>sink("pedido-entregue");
        var mensagens = saida.received().stream()
                .filter(mensagem -> mensagem.getPayload().idPedido().equals(pedido)).toList();
        assertEquals(totalEsperado, mensagens.size());
        var mensagem = mensagens.getLast();
        assertEquals("pedido.entregue",
                mensagem.getMetadata(OutgoingRabbitMQMetadata.class).orElseThrow().getRoutingKey());
        consumir("pedido-entregue-email", mensagem.getPayload());
    }

    private void consumir(String canal, Object payload) throws Exception {
        var resultado = new CompletableFuture<Void>();
        var mensagem = Message.of(JsonObject.mapFrom(payload))
                .withAck(() -> {
                    resultado.complete(null);
                    return CompletableFuture.completedFuture(null);
                })
                .withNack(erro -> {
                    resultado.completeExceptionally(erro);
                    return CompletableFuture.completedFuture(null);
                });
        connector.<Object>source(canal).send(mensagem);
        resultado.get(20, TimeUnit.SECONDS);
    }
}
