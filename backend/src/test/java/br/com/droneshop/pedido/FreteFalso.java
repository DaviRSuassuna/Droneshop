package br.com.droneshop.pedido;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import jakarta.annotation.security.PermitAll;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;

/**
 * Agregador de frete falso, que só existe nos testes (D34).
 *
 * No %test, quarkus.rest-client.frete.url aponta para cá. Devolve sempre dois
 * serviços dos Correios: PAC (mais barato e mais lento, vira PADRAO) e SEDEX
 * (mais rápido, vira EXPRESSA). CEP de destino começando com 99 simula o
 * agregador fora do ar (503). A rota só de teste GET /teste/ultima-requisicao
 * devolve o último pacote cotado, para conferir peso e dimensões.
 */
@PermitAll
@Path("/frete-falso")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class FreteFalso {

    public static final String CEP_AGREGADOR_FORA = "99010000";
    static final String TEXTO_PDF = "Etiqueta do Melhor Envio falso";

    private static final AtomicReference<Map<String, Object>> ULTIMA = new AtomicReference<>(Map.of());

    public enum EtapaEtiqueta {
        CARRINHO, CHECKOUT, GERACAO, IMPRESSAO
    }

    private static final Map<EtapaEtiqueta, Map<String, Object>> CORPOS_ETIQUETA = new ConcurrentHashMap<>();
    private static final Map<EtapaEtiqueta, Integer> CHAMADAS_ETIQUETA = new ConcurrentHashMap<>();
    private static final Map<String, Map<String, Object>> REMESSAS = new ConcurrentHashMap<>();
    private static final Set<String> PAGAS = ConcurrentHashMap.newKeySet();
    private static final Set<String> GERADAS = ConcurrentHashMap.newKeySet();
    private static final AtomicReference<String> ULTIMA_REMESSA = new AtomicReference<>();
    private static final AtomicBoolean OMITIR_PROXIMO_ID = new AtomicBoolean();
    private static final AtomicBoolean OMITIR_TAGS = new AtomicBoolean();
    private static final AtomicBoolean FALHAR_GERACAO = new AtomicBoolean();
    private static final AtomicBoolean FALHAR_PDF = new AtomicBoolean();
    private static final AtomicBoolean PDF_INVALIDO = new AtomicBoolean();

    @POST
    @Path("/api/v2/me/shipment/calculate")
    @SuppressWarnings("unchecked")
    public Response cotar(Map<String, Object> corpo) {
        ULTIMA.set(corpo);
        Map<String, Object> to = (Map<String, Object>) corpo.get("to");
        String cep = to == null ? "" : String.valueOf(to.get("postal_code")).replaceAll("\\D", "");
        if (cep.startsWith("99"))
            return Response.status(503).build();
        Map<String, Object> pacote = (Map<String, Object>) corpo.get("package");
        double peso = pacote == null ? 1 : Double.parseDouble(String.valueOf(pacote.get("weight")));
        return Response.ok(List.of(
                Map.of("id", 1, "name", "PAC", "price", Math.round((20 + peso * 5) * 100) / 100.0,
                        "delivery_time", 6, "company", Map.of("name", "Correios")),
                Map.of("id", 2, "name", "SEDEX", "price", Math.round((40 + peso * 8) * 100) / 100.0,
                        "delivery_time", 2, "company", Map.of("name", "Correios"))))
                .build();
    }

    @GET
    @Path("/teste/ultima-requisicao")
    public Map<String, Object> ultima() {
        return ULTIMA.get();
    }

    @POST
    @Path("/api/v2/me/cart")
    public Response adicionar(Map<String, Object> corpo) {
        registrar(EtapaEtiqueta.CARRINHO, corpo);
        var opcoesEnvio = (Map<?, ?>) corpo.get("options");
        if (opcoesEnvio != null && Boolean.TRUE.equals(opcoesEnvio.get("non_commercial"))
                && new java.math.BigDecimal(opcoesEnvio.get("insurance_value").toString())
                        .compareTo(new java.math.BigDecimal("1000")) > 0)
            return Response.status(422).entity(Map.of("message",
                    "E-CRT-0001: O valor segurado em envios não comerciais não pode ser maior que R$ 1.000,00."))
                    .build();
        String id = UUID.randomUUID().toString();
        var remessa = remessa(id, "pending");
        Map<String, Object> item = new HashMap<>(remessa);
        item.put("service", Map.of("id", corpo.get("service")));
        item.put("to", corpo.get("to"));
        var opcoes = (Map<?, ?>) corpo.get("options");
        item.put("tags", opcoes == null ? List.of() : opcoes.get("tags"));
        REMESSAS.put(id, item);
        ULTIMA_REMESSA.set(id);
        return Response.status(201).entity(OMITIR_PROXIMO_ID.getAndSet(false) ? Map.of() : remessa).build();
    }

    @GET
    @Path("/api/v2/me/cart")
    public Map<String, Object> listarCarrinho(@QueryParam("page") @DefaultValue("1") int pagina) {
        var itens = REMESSAS.entrySet().stream()
                .filter(item -> !PAGAS.contains(item.getKey()))
                .sorted(Map.Entry.comparingByKey())
                .map(Map.Entry::getValue)
                .toList();
        var dados = itens.stream().skip(pagina - 1L).limit(1).map(item -> {
            if (!OMITIR_TAGS.get())
                return item;
            var semTags = new HashMap<>(item);
            semTags.remove("tags");
            return semTags;
        }).toList();
        return Map.of("current_page", pagina, "last_page", Math.max(1, itens.size()), "data", dados);
    }

    @POST
    @Path("/api/v2/me/shipment/checkout")
    public Response comprar(Map<String, Object> corpo) {
        registrar(EtapaEtiqueta.CHECKOUT, corpo);
        List<?> ids = (List<?>) corpo.get("orders");
        if (!ids.stream().allMatch(REMESSAS::containsKey))
            return Response.status(404).build();
        if (ids.stream().anyMatch(PAGAS::contains))
            return Response.status(422).build();
        var ordens = ids.stream().map(Object::toString).map(id -> {
            PAGAS.add(id);
            return remessa(id, "released");
        }).toList();
        return Response.ok(Map.of("purchase", Map.of("orders", ordens))).build();
    }

    @POST
    @Path("/api/v2/me/shipment/generate")
    public Response gerar(Map<String, Object> corpo) {
        registrar(EtapaEtiqueta.GERACAO, corpo);
        if (FALHAR_GERACAO.getAndSet(false))
            return Response.status(503).build();
        List<?> ids = (List<?>) corpo.get("orders");
        Map<String, Object> geracoes = new HashMap<>(ids.stream().map(Object::toString).collect(Collectors.toMap(id -> id, id -> {
            boolean paga = PAGAS.contains(id);
            if (paga)
                GERADAS.add(id);
            return Map.of("status", paga, "message", paga ? "Etiqueta gerada" : "Remessa não paga");
        })));
        geracoes.put("generate_key", UUID.randomUUID().toString());
        return Response.ok(geracoes).build();
    }

    @POST
    @Path("/api/v2/me/shipment/print")
    public Response imprimir(Map<String, Object> corpo) {
        registrar(EtapaEtiqueta.IMPRESSAO, corpo);
        List<?> ids = (List<?>) corpo.get("orders");
        if (!"public".equals(corpo.get("mode")) || ids.isEmpty() || !GERADAS.containsAll(ids))
            return Response.status(422).build();
        return Response.ok(Map.of("url", urlImpressao(ids.getFirst().toString()))).build();
    }

    static String urlImpressao(String id) {
        return "https://frete.aeria.invalid/etiquetas/" + id;
    }

    @GET
    @Path("/api/v2/me/imprimir/pdf/{id}")
    public Response imprimirPdf(@PathParam("id") String id, @Context UriInfo uri) {
        if (FALHAR_PDF.getAndSet(false))
            return Response.status(503).build();
        if (!GERADAS.contains(id))
            return Response.status(404).build();
        String url = uri.getBaseUriBuilder().path(FreteFalso.class).path("pdf").path(id).build().toString();
        return Response.ok(List.of(url)).build();
    }

    @GET
    @Path("/pdf/{id}")
    @Produces("application/pdf")
    public Response baixarPdf(@PathParam("id") String id, @HeaderParam("Authorization") String autorizacao)
            throws IOException {
        if (autorizacao != null)
            return Response.status(400).build();
        if (!GERADAS.contains(id))
            return Response.status(404).build();
        if (PDF_INVALIDO.getAndSet(false))
            return Response.ok("resposta inválida", MediaType.TEXT_PLAIN).build();
        var saida = new ByteArrayOutputStream();
        try (var pdf = new PDDocument()) {
            var pagina = new PDPage();
            pdf.addPage(pagina);
            try (var fluxo = new PDPageContentStream(pdf, pagina)) {
                fluxo.beginText();
                fluxo.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                fluxo.newLineAtOffset(20, 700);
                fluxo.showText(TEXTO_PDF);
                fluxo.endText();
            }
            pdf.save(saida);
        }
        return Response.ok(saida.toByteArray()).build();
    }

    static void falharProximoPdf() {
        FALHAR_PDF.set(true);
    }

    static void invalidarProximoPdf() {
        PDF_INVALIDO.set(true);
    }

    static void falharProximaGeracao() {
        FALHAR_GERACAO.set(true);
    }

    static void omitirIdDaProximaRespostaDeCarrinho() {
        OMITIR_PROXIMO_ID.set(true);
    }

    static void omitirTagsNaListagem() {
        OMITIR_TAGS.set(true);
    }

    static String ultimaRemessa() {
        return ULTIMA_REMESSA.get();
    }

    static void limparEtiquetas() {
        CORPOS_ETIQUETA.clear();
        CHAMADAS_ETIQUETA.clear();
        REMESSAS.clear();
        PAGAS.clear();
        GERADAS.clear();
        ULTIMA_REMESSA.set(null);
        OMITIR_PROXIMO_ID.set(false);
        OMITIR_TAGS.set(false);
        FALHAR_GERACAO.set(false);
        FALHAR_PDF.set(false);
        PDF_INVALIDO.set(false);
    }

    static Map<String, Object> ultimoCorpo(EtapaEtiqueta etapa) {
        return CORPOS_ETIQUETA.get(etapa);
    }

    static int chamadas(EtapaEtiqueta etapa) {
        return CHAMADAS_ETIQUETA.getOrDefault(etapa, 0);
    }

    private static void registrar(EtapaEtiqueta etapa, Map<String, Object> corpo) {
        CORPOS_ETIQUETA.put(etapa, corpo);
        CHAMADAS_ETIQUETA.merge(etapa, 1, Integer::sum);
    }

    private static Map<String, String> remessa(String id, String status) {
        return Map.of("id", id, "status", status, "tracking", "RASTREIO-TESTE-" + id.substring(0, 8));
    }
}
