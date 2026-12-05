package br.com.droneshop.atendimento.resource;

import org.jboss.resteasy.reactive.RestForm;
import org.jboss.resteasy.reactive.multipart.FileUpload;

import br.com.droneshop.atendimento.model.AnexoAtendimento;
import br.com.droneshop.atendimento.service.AnexoService;
import br.com.droneshop.identidade.resource.UsuarioAtual;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/** Envio de foto ou vídeo para anexar depois à avaliação ou ao chamado (devolve o id para idsAnexos). */
@Path("conta/anexos")
@Produces(MediaType.APPLICATION_JSON)
public class ContaAnexoResource {

    public record AnexoResponseDTO(Long id, String nome, String url, String contentType, long tamanho) {
        public static AnexoResponseDTO de(AnexoAtendimento a) {
            return new AnexoResponseDTO(a.getId(), a.getNomeOriginal(), a.getUrl(), a.getContentType(), a.getTamanho());
        }
    }

    @Inject
    AnexoService service;

    @Inject
    UsuarioAtual usuarioAtual;

    @POST
    @RolesAllowed("CLIENTE")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    public AnexoResponseDTO enviar(@RestForm("arquivo") FileUpload arquivo) {
        return AnexoResponseDTO.de(service.enviar(usuarioAtual.id(), arquivo));
    }
}
