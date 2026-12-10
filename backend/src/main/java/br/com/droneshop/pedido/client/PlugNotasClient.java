package br.com.droneshop.pedido.client;

import java.util.List;
import java.util.Map;

import org.eclipse.microprofile.config.ConfigProvider;
import org.eclipse.microprofile.rest.client.annotation.ClientHeaderParam;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@RegisterRestClient(configKey = "plugnotas")
@Path("/nfe")
@Produces(MediaType.APPLICATION_JSON)
@ClientHeaderParam(name = "x-api-key", value = "{chaveApi}")
public interface PlugNotasClient {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Documento(String id) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Emissao(List<Documento> documents) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Resumo(String status, String numero, String serie, String chave, String emissao, String mensagem) {
    }

    default String chaveApi() {
        return ConfigProvider.getConfig().getValue("aeria.plugnotas.token", String.class).strip();
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    Emissao emitir(List<Map<String, Object>> notas);

    @GET
    @Path("/{id}/resumo")
    List<Resumo> consultar(@PathParam("id") String id);

    @GET
    @Path("/{id}/pdf")
    @Produces({ "application/pdf", MediaType.APPLICATION_JSON })
    Response pdf(@PathParam("id") String id);

    @GET
    @Path("/{id}/xml")
    @Produces({ MediaType.APPLICATION_XML, MediaType.APPLICATION_JSON })
    Response xml(@PathParam("id") String id);
}
