package br.com.droneshop.atendimento.dto;

import java.time.LocalDateTime;
import java.util.List;

import br.com.droneshop.atendimento.model.Avaliacao;
import br.com.droneshop.atendimento.model.StatusModeracao;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** DTOs das avaliações (#39). */
public final class AvaliacaoDTOs {

    private AvaliacaoDTOs() {
    }

    public record AvaliacaoRequestDTO(
            @NotNull(message = "Informe a nota (back)") @Min(value = 1, message = "A nota vai de 1 a 5 (back)") @Max(value = 5, message = "A nota vai de 1 a 5 (back)") Integer nota,
            @Size(max = 2000, message = "Comentário com até 2000 caracteres (back)") String comentario,
            @Size(max = 120, message = "Título com até 120 caracteres (back)") String titulo,
            @Size(max = 40, message = "Uso principal com até 40 caracteres (back)") String usoPrincipal,
            // fotos ou vídeo enviados antes em POST /conta/anexos
            List<Long> idsAnexos) {
    }

    public record Anexo(String nome, String url, String contentType) {
    }

    // versao: rótulo da versão avaliada no grupo (selo "Pro" do protótipo); null sem grupo
    public record AvaliacaoResponseDTO(Long id, int nota, String comentario, boolean compraVerificada,
            StatusModeracao status, PerguntaDTOs.Autor autor, PerguntaDTOs.ProdutoRef produto,
            LocalDateTime dataCadastro, String titulo, String usoPrincipal, String versao, List<Anexo> anexos) {
        public static AvaliacaoResponseDTO from(Avaliacao a) {
            return from(a, List.of());
        }

        public static AvaliacaoResponseDTO from(Avaliacao a, List<Anexo> anexos) {
            return new AvaliacaoResponseDTO(a.getId(), a.getNota(), a.getComentario(), a.isCompraVerificada(),
                    a.getStatus(), new PerguntaDTOs.Autor(PerguntaDTOs.primeiroNome(a.getCliente().getNome())),
                    new PerguntaDTOs.ProdutoRef(a.getProduto().getId(), a.getProduto().getNome(),
                            a.getProduto().getSlug()),
                    a.getDataCadastro(), a.getTitulo(), a.getUsoPrincipal(), a.getProduto().getRotuloNoGrupo(),
                    anexos);
        }
    }

    /**
     * Resumo público: média e quantidade das aprovadas, com os itens. Com grupo, o padrão junta as
     * versões ("Todas as versões · 128"); quantidadeDoProduto é a contagem só da versão aberta.
     * distribuicao[0] são as notas 5, distribuicao[4] as notas 1 (barras do protótipo).
     */
    public record AvaliacoesProdutoDTO(Double media, long quantidade, List<AvaliacaoResponseDTO> itens,
            long quantidadeDoProduto, long quantidadeDoGrupo, List<Long> distribuicao) {
    }
}
