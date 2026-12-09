package br.com.droneshop.pagamento;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import jakarta.annotation.security.PermitAll;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * Mercado Pago falso, que só existe nos testes (D34).
 *
 * No %test, quarkus.rest-client.mercadopago.url aponta para cá. Imita só o
 * pedaço da API que a #27 e a #36 usam:
 * - POST /v1/payments: cartão "tok_recusado" é recusado, "tok_gateway_fora" dá
 *   erro 500, "tok_gateway_instavel" dá 500 nas duas primeiras chamadas de cada chave, qualquer outro cartão é aprovado; PIX e boleto ficam pendentes;
 * - GET /v1/payments/{id}: status atual (é o que o webhook consulta);
 * - POST /v1/payments/{id}/refunds: estorno sempre aprovado.
 * Rota só de teste: POST /teste/{id}/status muda o status, como se o cliente
 * tivesse pago o PIX.
 */
@PermitAll
@Path("/mercadopago-falso")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class MercadoPagoFalso {

    public static final String CARTAO_APROVADO = "tok_aprovado";
    public static final String CARTAO_RECUSADO = "tok_recusado";
    public static final String GATEWAY_FORA = "tok_gateway_fora";
    public static final String GATEWAY_INSTAVEL = "tok_gateway_instavel";

    private static final AtomicLong SEQ = new AtomicLong(9_000_000);
    private static final Map<String, Map<String, Object>> PAGAMENTOS = new ConcurrentHashMap<>();
    private static final Map<String, String> IDS_POR_CHAVE = new ConcurrentHashMap<>();
    private static final Map<String, Integer> FALHAS_POR_CHAVE = new ConcurrentHashMap<>();
    private static final Map<String, String> TIPOS = Map.of(
            "visa", "credit_card", "master", "credit_card", "credit_card", "credit_card",
            "bolbradesco", "ticket", "outro_ticket", "ticket", "pix", "bank_transfer",
            "account_money", "account_money");

    @GET
    @Path("/v1/payment_methods")
    public Response listarMetodos() {
        return Response.ok(TIPOS.entrySet().stream()
                .map(m -> Map.of("id", m.getKey(), "payment_type_id", m.getValue())).toList()).build();
    }

    @POST
    @Path("/v1/payments")
    public Response criar(@HeaderParam("X-Idempotency-Key") String chave, Map<String, Object> corpo) {
        if (chave == null || chave.isBlank() || !(corpo.get("payer") instanceof Map<?, ?> pagador)
                || !(pagador.get("email") instanceof String email) || email.isBlank()
                || !(corpo.get("external_reference") instanceof String referencia) || referencia.isBlank())
            return Response.status(400).build();
        String metodo = String.valueOf(corpo.get("payment_method_id"));
        String tipo = TIPOS.get(metodo);
        if (tipo == null)
            return Response.status(400).build();
        String token = String.valueOf(corpo.get("token"));
        if (GATEWAY_FORA.equals(token))
            return Response.serverError().build();
        if (GATEWAY_INSTAVEL.equals(token) && FALHAS_POR_CHAVE.merge(chave, 1, Integer::sum) <= 2)
            return Response.serverError().build();
        String id = IDS_POR_CHAVE.computeIfAbsent(chave, ignorada -> String.valueOf(SEQ.incrementAndGet()));
        Map<String, Object> pagamento = PAGAMENTOS.computeIfAbsent(id, ignorado -> resposta(id, metodo, tipo, token, corpo));
        return Response.ok(pagamento).build();
    }

    private static Map<String, Object> resposta(String id, String metodo, String tipo, String token,
            Map<String, Object> corpo) {
        Map<String, Object> pagamento = new ConcurrentHashMap<>(corpo);
        pagamento.put("id", id);
        if ("credit_card".equals(tipo)) {
            boolean recusado = CARTAO_RECUSADO.equals(token);
            pagamento.put("status", recusado ? "rejected" : "approved");
            pagamento.put("status_detail", recusado ? "cc_rejected_other_reason" : "accredited");
        } else {
            pagamento.put("status", "pending");
            pagamento.put("status_detail", "pending_waiting_payment");
        }
        if ("pix".equals(metodo)) {
            pagamento.put("point_of_interaction", Map.of("transaction_data", Map.of(
                    "qr_code", "pix-falso-" + id, "qr_code_base64", "cGl4LWZhbHNv",
                    "ticket_url", "https://pagamento.example/pix/" + id)));
        }
        if ("ticket".equals(tipo)) {
            pagamento.put("transaction_details", Map.of("external_resource_url", "https://pagamento.example/boleto/" + id));
            pagamento.put("barcode", Map.of("content", "1234567890"));
        }
        return pagamento;
    }

    @GET
    @Path("/v1/payments/{id}")
    public Response consultar(@PathParam("id") String id) {
        Map<String, Object> p = PAGAMENTOS.get(id);
        return p == null ? Response.status(404).build() : Response.ok(p).build();
    }

    @POST
    @Path("/v1/payments/{id}/refunds")
    public Response estornar(@PathParam("id") String id, Map<String, Object> corpo) {
        if (!PAGAMENTOS.containsKey(id))
            return Response.status(404).build();
        return Response.ok(Map.of("id", SEQ.incrementAndGet(), "payment_id", id,
                "amount", corpo.get("amount"), "status", "approved")).build();
    }

    @POST
    @Path("/teste/{id}/status")
    public Response mudarStatus(@PathParam("id") String id, Map<String, Object> corpo) {
        Map<String, Object> p = PAGAMENTOS.get(id);
        if (p == null)
            return Response.status(404).build();
        p.put("status", corpo.get("status"));
        return Response.noContent().build();
    }
}
