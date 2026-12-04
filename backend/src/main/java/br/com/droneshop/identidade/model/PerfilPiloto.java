package br.com.droneshop.identidade.model;

import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonFormat;

/** Perfil de piloto do cliente, como na tela de perfil do protótipo (conta-perfil.html). */
@JsonFormat(shape = JsonFormat.Shape.OBJECT)
public enum PerfilPiloto {
    PROFISSIONAL(1L, "PROFISSIONAL"),
    RECREATIVO(2L, "RECREATIVO"),
    CORPORATIVO(3L, "CORPORATIVO");

    private final Long id;
    private final String nome;

    PerfilPiloto(Long id, String nome) {
        this.id = id;
        this.nome = nome;
    }

    public Long getId() {
        return id;
    }

    public String getNome() {
        return nome;
    }

    public static PerfilPiloto valueOf(Long id) {
        if (id == null)
            return null;
        for (PerfilPiloto p : values()) {
            if (Objects.equals(p.getId(), id))
                return p;
        }
        return null;
    }
}
