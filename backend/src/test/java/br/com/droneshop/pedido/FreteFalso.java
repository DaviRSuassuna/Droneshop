package br.com.droneshop.pedido;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import jakarta.annotation.security.PermitAll;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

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

    private static final AtomicReference<Map<String, Object>> ULTIMA = new AtomicReference<>(Map.of());

    public enum EtapaEtiqueta {
        CARRINHO, CHECKOUT, GERACAO, IMPRESSAO
    }

    private static final Map<EtapaEtiqueta, Map<String, Object>> CORPOS_ETIQUETA = new ConcurrentHashMap<>();
    private static final Map<EtapaEtiqueta, Integer> CHAMADAS_ETIQUETA = new ConcurrentHashMap<>();
    private static final Set<String> REMESSAS = ConcurrentHashMap.newKeySet();
    private static final Set<String> PAGAS = ConcurrentHashMap.newKeySet();
    private static final Set<String> GERADAS = ConcurrentHashMap.newKeySet();
    private static final AtomicBoolean FALHAR_GERACAO = new AtomicBoolean();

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
        String id = UUID.randomUUID().toString();
        REMESSAS.add(id);
        return Response.status(201).entity(remessa(id, "pending")).build();
    }

    @POST
    @Path("/api/v2/me/shipment/checkout")
    public Response comprar(Map<String, Object> corpo) {
        registrar(EtapaEtiqueta.CHECKOUT, corpo);
        List<?> ids = (List<?>) corpo.get("orders");
        if (!REMESSAS.containsAll(ids))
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
        var geracoes = ids.stream().map(Object::toString).collect(Collectors.toMap(id -> id, id -> {
            boolean paga = PAGAS.contains(id);
            if (paga)
                GERADAS.add(id);
            return Map.of("status", paga, "message", paga ? "Etiqueta gerada" : "Remessa não paga");
        }));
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

    static void falharProximaGeracao() {
        FALHAR_GERACAO.set(true);
    }

    static void limparEtiquetas() {
        CORPOS_ETIQUETA.clear();
        CHAMADAS_ETIQUETA.clear();
        REMESSAS.clear();
        PAGAS.clear();
        GERADAS.clear();
        FALHAR_GERACAO.set(false);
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
