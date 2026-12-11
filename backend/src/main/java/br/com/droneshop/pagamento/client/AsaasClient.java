package br.com.droneshop.pagamento.client;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.eclipse.microprofile.config.ConfigProvider;
import org.eclipse.microprofile.rest.client.annotation.ClientHeaderParam;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

@RegisterRestClient(configKey = "asaas")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@ClientHeaderParam(name = "access_token", value = "{tokenAcesso}", required = false)
@ClientHeaderParam(name = "User-Agent", value = "Aeria Drones")
public interface AsaasClient {

    record NovoCliente(String name, String cpfCnpj, String email) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ClienteGateway(String id) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ClientesGateway(List<ClienteGateway> data) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record NovoPagamento(String customer, String billingType, BigDecimal value, BigDecimal totalValue,
            Integer installmentCount, LocalDate dueDate, String remoteIp, String externalReference,
            Cartao creditCard, Titular creditCardHolderInfo, String creditCardToken) {
    }

    record Cartao(String holderName, String number, String expiryMonth, String expiryYear, String ccv) {
    }

    record Titular(String name, String email, String cpfCnpj, String postalCode, String addressNumber, String phone) {
    }

    record Tokenizacao(String customer, String remoteIp, Cartao creditCard, Titular creditCardHolderInfo) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record CartaoGateway(String creditCardNumber, String creditCardBrand, String creditCardToken) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record PagamentoGateway(String id, String status, String invoiceUrl, String externalReference,
            CartaoGateway creditCard) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PixGateway(String encodedImage, String payload, String expirationDate) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record StatusGateway(String status) {
    }

    record NovoEstorno(BigDecimal value) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ErrosGateway(List<ErroGateway> errors) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ErroGateway(String description) {
    }

    default String tokenAcesso() {
        return ConfigProvider.getConfig().getOptionalValue("aeria.asaas.token", String.class)
                .filter(token -> !token.isBlank()).orElse(null);
    }

    @POST
    @Path("/customers")
    ClienteGateway criarCliente(NovoCliente cliente);

    @GET
    @Path("/customers")
    ClientesGateway listarClientes(@QueryParam("cpfCnpj") String documento, @QueryParam("limit") int limite);

    @POST
    @Path("/payments")
    PagamentoGateway criar(NovoPagamento pagamento);

    @GET
    @Path("/payments/{id}")
    PagamentoGateway consultar(@PathParam("id") String id);

    @GET
    @Path("/payments/{id}/status")
    StatusGateway consultarStatus(@PathParam("id") String id);

    @GET
    @Path("/payments/{id}/pixQrCode")
    PixGateway consultarPix(@PathParam("id") String id);

    @POST
    @Path("/creditCard/tokenizeCreditCard")
    CartaoGateway tokenizar(Tokenizacao tokenizacao);

    @POST
    @Path("/payments/{id}/refund")
    void estornar(@PathParam("id") String id, NovoEstorno estorno);

    @POST
    @Path("/sandbox/payment/{id}/confirm")
    void confirmarPix(@PathParam("id") String id);
}
