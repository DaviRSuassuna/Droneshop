package br.com.droneshop.identidade.model.converterjpa;

import br.com.droneshop.identidade.model.PerfilPiloto;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class PerfilPilotoConverter implements AttributeConverter<PerfilPiloto, Long> {

    @Override
    public Long convertToDatabaseColumn(PerfilPiloto perfil) {
        return (perfil == null) ? null : perfil.getId();
    }

    @Override
    public PerfilPiloto convertToEntityAttribute(Long id) {
        return PerfilPiloto.valueOf(id);
    }

}
