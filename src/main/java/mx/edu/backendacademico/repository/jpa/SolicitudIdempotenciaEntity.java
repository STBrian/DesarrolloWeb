package mx.edu.backendacademico.repository.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "solicitudes_idempotencia")
public class SolicitudIdempotenciaEntity {
    @Id
    @Column(length = 100)
    private String clave;

    @Column(nullable = false, length = 64)
    private String huella;

    @Column(name = "alumno_id", nullable = false)
    private Long alumnoId;

    @Column(name = "creado_en", nullable = false)
    private Instant creadoEn;

    protected SolicitudIdempotenciaEntity() {}

    public SolicitudIdempotenciaEntity(String clave, String huella, Long alumnoId) {
        this.clave = clave;
        this.huella = huella;
        this.alumnoId = alumnoId;
        this.creadoEn = Instant.now();
    }

    public String getClave() { return clave; }
    public String getHuella() { return huella; }
    public Long getAlumnoId() { return alumnoId; }
    public Instant getCreadoEn() { return creadoEn; }
}
