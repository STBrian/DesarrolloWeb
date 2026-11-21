-- Registra claves de idempotencia para garantizar ejecución única de operaciones POST.
CREATE TABLE solicitudes_idempotencia (
    clave VARCHAR(100) NOT NULL,
    huella VARCHAR(64) NOT NULL,
    alumno_id BIGINT NOT NULL,
    creado_en TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_solicitudes_idempotencia PRIMARY KEY (clave),
    CONSTRAINT fk_idempotencia_alumno FOREIGN KEY (alumno_id) REFERENCES alumnos(id)
);
