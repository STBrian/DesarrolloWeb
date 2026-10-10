# Explicación reto U03
Se solicitó agregar un método `reactivar` a Alumno. Se agregó el siguiente código:
```java
public Alumno reactivar() {
    return new Alumno(id, matricula, nombre, correo, EstatusAlumno.ACTIVO);
}
```

Y se agregó la prueba para verificar que el resto de datos se mantienen iguales después de la reactivación
```java
@Test void altaConservaIdentidadSinModificarElOriginal() {
    var alumno = new Alumno(1L, " a001 ", "Ada", "ada@u.mx", EstatusAlumno.BAJA);
    var alta = alumno.reactivar();

    assertEquals("A001", alta.matricula());
    assertEquals(alumno.id(), alta.id());
    assertEquals(EstatusAlumno.ACTIVO, alta.estatus());
    assertEquals(EstatusAlumno.BAJA, alumno.estatus());
    assertNotSame(alumno, alta);
}
```

Se solicitó también agregar una segunda prueba para comparar dos valores con el mismo id y distinto correo donde
se crearon dos records de Alumno con mismo ID pero diferentes correos y se comprobó que el método de comparación
retorne como falso al comparar los objetos debido a que el correo es distinto aunque el ID sea el mismo
```java
@Test void compararIdYCorreo() {
    var alumno1 = new Alumno(
            1L, "A001", "Ada", "ada@u.mx", EstatusAlumno.ACTIVO
    );

    var alumno2 = new Alumno(
            1L, "A001", "Ada", "ada.nuevo@u.mx", EstatusAlumno.ACTIVO
    );

    // Debería retornar que son diferentes aunque tengan el mismo ID
    assertNotEquals(alumno1, alumno2);
}
```

Explicación: La igualdad académica está representada por el ID del estudiante, sin embargo, en un record de Java
la igualdad se realiza comparando todos los componentes de ambos records mediante el método `equals()` que se genera
automáticamente al definir un record.

Nota: El repositorio se encuentra en la rama `retoU3` correspondiente al reto de la unidad 03. Para revisar la solución 
de esta unidad es necesario cambiar la rama a `main`.