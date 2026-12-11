package br.com.droneshop.pedido;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.fasterxml.jackson.databind.JsonNode;

import br.com.droneshop.pedido.client.PlugNotasClient.Resumo;
import jakarta.annotation.security.PermitAll;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@PermitAll
@Path("/plugnotas-falso/nfe")
@Produces(MediaType.APPLICATION_JSON)
public class PlugNotasFalso {

    static final byte[] PDF = "%PDF-1.4\nDANFE de teste\n%%EOF".getBytes(StandardCharsets.US_ASCII);
    static final byte[] XML = "<nfeProc>NF-e de teste</nfeProc>".getBytes(StandardCharsets.UTF_8);
    static final String NUMERO = "123";
    static final String SERIE = "805";

    private static final AtomicInteger EMISSOES = new AtomicInteger();
    private static final AtomicReference<EmissaoRecebida> ULTIMA = new AtomicReference<>();
    private static final Map<String, Status> STATUS = new ConcurrentHashMap<>();
    private static final Map<String, String> POR_INTEGRACAO = new ConcurrentHashMap<>();

    enum Status {
        PROCESSANDO, CONCLUIDO, REJEITADO
    }

    record EmissaoRecebida(String id, JsonNode corpo) {
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    public Response emitir(JsonNode corpo) {
        String idIntegracao = corpo.get(0).get("idIntegracao").asText();
        String existente = POR_INTEGRACAO.get(idIntegracao);
        if (existente != null)
            return Response.status(409).type(MediaType.APPLICATION_JSON).entity(Map.of("error", Map.of(
                    "message", "Já existe uma NFe com os parâmetros informados",
                    "data", Map.of("current", Map.of("id", existente, "idIntegracao", idIntegracao))))).build();
        String id = Integer.toString(EMISSOES.incrementAndGet());
        STATUS.put(id, Status.PROCESSANDO);
        POR_INTEGRACAO.put(idIntegracao, id);
        ULTIMA.set(new EmissaoRecebida(id, corpo));
        return Response.ok(Map.of("documents", List.of(Map.of("id", id, "idIntegracao", idIntegracao)),
                "message", "Nota recebida.", "protocol", id)).build();
    }

    /** Simula nota aceita pelo PlugNotas numa tentativa anterior que a Aeria não chegou a gravar. */
    static void jaEmitida(String idIntegracao, String id) {
        STATUS.put(id, Status.PROCESSANDO);
        POR_INTEGRACAO.put(idIntegracao, id);
    }

    @GET
    @Path("/{id}/resumo")
    public List<Resumo> consultar(@PathParam("id") String id) {
        Status status = statusDaNota(id);
        return List.of(switch (status) {
            case PROCESSANDO -> new Resumo(status.name(), null, null, null, null, null);
            case CONCLUIDO -> new Resumo(status.name(), NUMERO, null, chave(id), "10/12/2026", null);
            case REJEITADO -> new Resumo(status.name(), null, null, null, null, "Nota rejeitada no teste.");
        });
    }

    @GET
    @Path("/{id}/pdf")
    @Produces("application/pdf")
    public byte[] pdf(@PathParam("id") String id) {
        statusDaNota(id);
        return PDF;
    }

    @GET
    @Path("/{id}/xml")
    @Produces(MediaType.APPLICATION_XML)
    public byte[] xml(@PathParam("id") String id) {
        statusDaNota(id);
        return XML;
    }

    static EmissaoRecebida ultimaEmissao() {
        return ULTIMA.get();
    }

    static int emissoes() {
        return EMISSOES.get();
    }

    static void definirStatus(String id, Status status) {
        STATUS.replace(id, status);
    }

    static String chave(String id) {
        return "4120100818716800016055" + SERIE + String.format("%019d", Math.abs((long) id.hashCode()));
    }

    private static Status statusDaNota(String id) {
        Status status = STATUS.get(id);
        if (status == null)
            throw new NotFoundException();
        return status;
    }
}
