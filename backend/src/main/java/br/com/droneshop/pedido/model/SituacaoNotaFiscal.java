package br.com.droneshop.pedido.model;

import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonFormat;

@JsonFormat(shape = JsonFormat.Shape.OBJECT)
public enum SituacaoNotaFiscal {
    PROCESSANDO(1L, "PROCESSANDO"),
    AUTORIZADA(2L, "AUTORIZADA"),
    REJEITADA(3L, "REJEITADA");

    private final Long id;
    private final String nome;

    SituacaoNotaFiscal(Long id, String nome) {
        this.id = id;
        this.nome = nome;
    }

    public Long getId() {
        return id;
    }

    public String getNome() {
        return nome;
    }

    public static SituacaoNotaFiscal valueOf(Long id) {
        for (SituacaoNotaFiscal situacao : values()) {
            if (Objects.equals(situacao.id, id))
                return situacao;
        }
        return null;
    }
}
