package ma.upf.j2ee.backend.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.io.Serializable;

@Embeddable
public record AdresseLivraison(
        @NotBlank @Size(max=120) String destinataire,
        @NotBlank @Size(max=200) String rue,
        @NotBlank @Size(max=100) String ville,
        @NotBlank @Size(max=20) @Column(name="code_postal") String codePostal,
        @NotBlank @Size(max=80) String pays) implements Serializable {}
