# Explicación reto U07

Se creó una nueva migración con Flyway para agregar una restricción `CHECK` sobre el nombre de los alumnos sin modificar el archivo `V1`, asegurando la integridad referencial y comprobando el comportamiento frente a filas existentes.

## 1. Migración nueva (`V2__nombre_no_vacio.sql`)

Sin reescribir ni alterar `src/main/resources/db/migration/V1__crear_alumnos.sql` (lo cual invalidaría el checksum registrado en Flyway), se creó el archivo `src/main/resources/db/migration/V2__nombre_no_vacio.sql`:

```sql
ALTER TABLE alumnos
    ADD CONSTRAINT ck_nombre_no_vacio CHECK (LENGTH(TRIM(nombre)) > 0);
```

Esta restricción garantiza a nivel de base de datos que la columna `nombre` no contenga cadenas vacías ni compuestas únicamente por espacios en blanco, alineando la base de datos con las invariantes del dominio Java (`Alumno`).

## 2. Historial de Flyway (`flyway_schema_history`)

Al arrancar la aplicación con el perfil `jpa`, Flyway detecta y aplica la nueva migración de manera incremental:

```text
 installed_rank | version |   description   | type |         script          |  checksum  |        installed_on        | success 
----------------+---------+-----------------+------+-------------------------+------------+----------------------------+---------
              1 | 1       | crear alumnos   | SQL  | V1__crear_alumnos.sql   | 2088830182 | 2026-10-29 16:58:22.07487  | t
              2 | 2       | nombre no vacio | SQL  | V2__nombre_no_vacio.sql | -438380133 | 2026-10-29 16:58:22.134489 | t
```

Ambas migraciones figuran con `success = t`, conservando el historial auditable y versionado del esquema.

## 3. ¿Qué ocurriría si ya existieran filas incompatibles?

Cuando PostgreSQL ejecuta:
```sql
ALTER TABLE alumnos ADD CONSTRAINT ck_nombre_no_vacio CHECK (LENGTH(TRIM(nombre)) > 0);
```
realiza automáticamente un escaneo de todas las filas existentes en la tabla para validar que satisfagan la condición.

Si ya existieran filas con `nombre = ''` o `nombre = '   '`, la operación aborta de inmediato con el siguiente error de PostgreSQL:
```text
ERROR: check constraint "ck_nombre_no_vacio" of relation "alumnos" is violated by some row
```

En ese escenario:
- Gracias a que PostgreSQL soporta DDL transaccional, los cambios de la migración se revierten (*rollback*).
- Flyway registra la migración como fallida (`success = false`) en `flyway_schema_history` e interrumpe el despliegue de la aplicación.
- Para remediarlo en un entorno de producción, es obligatorio realizar previamente una limpieza o saneamiento de los datos incompatibles (por ejemplo, con un script de `UPDATE` antes de aplicar la restricción), o bien aplicar la restricción con `NOT VALID` y luego validarla con `VALIDATE CONSTRAINT` una vez corregidos los registros.

## 4. Demostración en copia de laboratorio: la tabla no se recrea desde cero

Se validó el comportamiento sobre una copia de laboratorio de la base de datos con datos precargados:

```sql
-- 1. Estado antes de aplicar V2 (con 1 fila existente):
SELECT 'alumnos'::regclass::oid AS table_oid, 
       pg_relation_filenode('alumnos'::regclass) AS filenode, 
       count(*) AS filas 
FROM alumnos;

-- Resultado:
--  table_oid | filenode | filas 
-- -----------+----------+-------
--      16425 |    16425 |     1

-- 2. Aplicación de la migración:
ALTER TABLE alumnos ADD CONSTRAINT ck_nombre_no_vacio CHECK (LENGTH(TRIM(nombre)) > 0);

-- 3. Estado después de aplicar V2:
SELECT 'alumnos'::regclass::oid AS table_oid_after, 
       pg_relation_filenode('alumnos'::regclass) AS filenode_after, 
       count(*) AS filas_after 
FROM alumnos;

-- Resultado:
--  table_oid_after | filenode_after | filas_after 
-- -----------------+----------------+-------------
--            16425 |          16425 |           1
```

### Evidencia:
- **Identidad de tabla (`table_oid` y `filenode`):** El OID en `pg_class` y el identificador de archivo en disco (`filenode`) son exactamente los mismos (`16425`). En PostgreSQL, `ALTER TABLE ... ADD CONSTRAINT ... CHECK` solo modifica los metadatos en el catálogo (`pg_constraint`) y valida las filas; **no realiza un *table rewrite* ni recrea la tabla desde cero**.
- **Conservación de datos:** La fila previamente almacenada (`filas = 1`) permanece intacta y accesible sin pérdida ni reseteo de secuencias.

Nota: El repositorio se encuentra en la rama `retoU7` correspondiente al reto de la unidad 07. Para revisar la solución de esta unidad es necesario cambiar la rama a `main`.
