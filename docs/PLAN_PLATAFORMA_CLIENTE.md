# Plan: BoxManager como plataforma real para un gimnasio HYROX + fuerza

Fecha: 2026-11-30. Demo: 4 dic. Entrega final: 11 dic.
Regla del curso: solo temario + guía. Todo lo que quede fuera se marca como **[FUERA DE TEMARIO]** con su motivo y su alternativa.

## Objetivo

Que un cliente pueda hacer todo el camino sin ayuda de recepción:
registrarse → elegir plan → ver el horario → reservar / cancelar → recibir correos → ver sus facturas y sus marcas.
Y que el gimnasio pueda operar de verdad: horario diario con varias clases, renovaciones, datos que sobreviven a un reinicio.

## Estado de partida (verificado 2026-11-30)

- El código principal compila. La reestructuración `Person` (Member, Coach, Receptionist, FinanceOfficer, Admin) está hecha.
- **Los tests NO compilan**: siguen usando `AppUser` / `AppUserRepository`, que ya no existen.
- Ya existe: `MemberService.signUp` (sin página web), recordatorios 24 h (@Scheduled), lista de espera, cuota, facturas,
  `ConsoleNotificationSender` (log + tabla), rol CLIENT con solo el Dashboard.
- Falta: página de registro, páginas de cliente, correo, horario denso, persistencia.

## Fases (en orden; cada una termina con `mvn clean test` en verde)

### Fase 1 — Base en verde  ✅ HECHA (241 tests)
- Adaptar los tests al modelo `Person` (Fixtures, servicios, integración, web).
- `mvn clean test` verde. Sin funcionalidad nueva.

### Fase 2 — Persistencia  ✅ HECHA (246 tests; probado en el JAR real con reinicio)
- **Decisión (cambia mi propuesta anterior):** base de datos H2 **en archivo** (`./data/boxmanager`) en vez de memoria.
  Los datos sobreviven al reinicio con un cambio de configuración, sin reescribir 12 repositorios ni el bloqueo del "último cupo".
  `DataLoader` ya se salta si hay datos.
- Más un **volcado a JSON** (`data/boxmanager-export.json`) que se puede abrir y leer, usando escritura de archivos del temario.
  Es de solo lectura (no se importa), así que no hay riesgo de corromper datos.
- Los tests siguen en memoria.
- Pendiente para la fase 8: README (línea 28) y running-instructions.txt (línea 38) aún dicen "H2 en memoria".

### Fase 3 — Registro y portal del cliente  ✅ HECHA (275 tests; probado en el JAR real)
- Página pública `/register`: nombre, apellidos, correo, teléfono, usuario, contraseña (mínimo 8, confirmación, correo único).
- Tras registrarse, entra directamente.
- Menú CLIENT: **Horario**, **Mis reservas**, **Mi plan**, **Mis facturas**, **Mis marcas**, **Mi perfil**.
- Un cliente solo ve y toca sus propios datos (comprobado en servicios y con tests de 403).
- Reservar y cancelar desde el horario. Antes de cancelar se avisa de la tarifa si queda menos de 12 h.
  La lista de espera muestra su posición.
- Mi perfil: cambiar datos y contraseña.
- Hecho además (hallazgos de seguridad): un cliente podía listar a todos los socios, ver reservas y nombres de cualquier clase,
  los totales del gimnasio y las notificaciones; ya no (`Person.canSeeAllClients` / `canViewMember`).
  La cabecera `X-User-Id` identificaba a cualquiera sin contraseña: ahora está desactivada
  (`boxmanager.api.allow-user-id-header=false`; solo los tests la activan). La API se usa con HTTP Basic.
- El correo es el nombre de usuario del cliente (sin distinguir mayúsculas) y debe ser único.
- Pendiente para la fase 8 (documentación): README y running-instructions deben explicar que `X-User-Id` está
  desactivada y usar `curl -u usuario:contraseña`; describir las páginas del cliente.

### Fase 4 — Planes y pago para el cliente nuevo  ✅ HECHA
- Un cliente recién registrado no tiene plan y no puede reservar. Se necesita una vía:
  elegir plan (Unlimited, pack de 10, drop-in) → se crea la factura → botón **"Pagar"**.
- **El pago es simulado** (no hay pasarela real; una pasarela sería **[FUERA DE TEMARIO]**). Se registra como un pago normal y se audita.
- Renovación: aviso 7 días antes del vencimiento y factura de renovación al vencer. Congelar plan desde el portal.

### Fase 5 — Correos y calendario  ✅ HECHA
- Correos para: bienvenida, reserva confirmada, entrada en lista de espera, ascenso desde la lista de espera,
  cancelación, clase cancelada por el gimnasio, recordatorio 24 h, factura emitida, factura vencida, plan por vencer.
- Cada correo se manda a la dirección que puso el cliente.
- **Entrega:** por defecto se escribe como archivo de texto en `data/outbox/` (se ve en la demo) y queda en el log de notificaciones.
  El envío por SMTP real necesita `spring-boot-starter-mail` → **[FUERA DE TEMARIO]**. Se deja detrás de
  `boxmanager.mail.enabled=false` y solo se activa si el equipo lo aprueba.
- **"Sync up"**: cada reserva ofrece un archivo `.ics` ("Añadir a mi calendario", texto plano generado a mano)
  y el correo de confirmación lo incluye.
- Preferencia del cliente: activar o no recordatorios.

### Fase 6 — Horario realista  ✅ HECHA
- Más profesores: 2 de HYROX y 2 de fuerza. Salas: HYROX Arena, Strength Floor, Studio.
- Cada día, plantilla semanal:
  - HYROX: 07:00, 09:30, 12:15, 18:00, 19:30.
  - Fuerza: 08:00, 10:30, 17:00, 18:30, 20:00.
  - Sábado: menos clases. Domingo: abierto con 2 clases o cerrado, según se decida.
- Botón de recepción **"Generar las próximas 4 semanas"** (sin duplicar y respetando conflictos de sala y profesor).
  `DataLoader` genera ya 2 semanas.
- Horario del cliente: vista por día, filtro HYROX / Fuerza, plazas libres visibles.

### Fase 7 — Operación diaria (lo que un gimnasio necesita)  ✅ HECHA
- Recepción: reservar y cancelar por un cliente, ver quién viene hoy, hacer check-in.
- Entrenador: ver su lista de la clase y marcar asistencia (ya existe; se revisa la interfaz).
- Dashboard con ocupación por clase, ingresos del mes y facturas vencidas.
- Cancelar o mover una clase avisa por correo a los inscritos (ya existe parcialmente).
- Recuperar contraseña: genera un enlace y lo escribe en el outbox (sin SMTP).

### Fase 8 — Calidad y entrega  ✅ HECHA
- Tests nuevos por fase (registro, privacidad, reglas de reserva, correos, generador de horario). Cobertura de servicios ≥ 70 %.
- Prueba de punta a punta sobre el JAR real: registrarse, comprar, reservar, recibir el correo, reiniciar y comprobar que los datos siguen.
- Actualizar README, running-instructions, STUDY_GUIDE y AI_USAGE_LOG con las clases nuevas y los puntos fuera de temario.
- Guion de demo del cliente (solo si el equipo lo pide).

## Revisión del plan (2026-11-30, contra el código)
1. **Fase 2:** `spring.jpa.hibernate.ddl-auto=create-drop` borra todo al arrancar. Con la base en archivo hay que usar `update`.
   `data/` va al `.gitignore`.
2. **Fase 2 + 6:** con datos persistentes, el horario de ejemplo envejece. El generador de horario se ejecuta al arrancar
   y completa solo las semanas que falten (sin duplicar).
3. **Fase 4:** hoy solo Finanzas registra pagos (`canManageBilling`). El pago del cliente necesita una regla nueva y
   explícita: un cliente solo puede pagar **sus propias** facturas, con pago simulado, y queda en la auditoría.
4. **Fase 3:** cada página nueva del cliente es una entrada en `WebPage` con `Role.CLIENT` (declarar la ruta específica
   antes que la general). `/register` va en `permitAll` de `SecurityConfig`.
5. **Fase 5:** `NotificationSender.send` recibe un `Member`. Vale para clientes. La recuperación de contraseña (fase 7)
   también es de clientes, así que no hace falta cambiar la interfaz.
6. **Fase 6:** `createSession` exige actor RECEPTIONIST. El generador usa esa misma comprobación; sin profesores
   suficientes, los horarios se solaparían, por eso se añaden 2 profesores por especialidad.
7. Orden confirmado: 1 → 2 → 3 → 4 → 5 → 6 → 7 → 8. Las fases 3 y 4 forman el camino mínimo del cliente.

## Fuera de temario que se tocará (decisión del equipo antes de usarlo)
| Cosa | Para qué | Alternativa dentro del temario |
|------|----------|--------------------------------|
| SMTP real (spring-boot-starter-mail) | Enviar correo de verdad | Correo escrito como archivo de texto en `data/outbox/` (por defecto) |
| Jackson para el JSON del volcado | Escribir el JSON | Ya está en Spring Web; alternativa: armar el texto a mano con StringBuilder |
| H2 en archivo | Persistencia | Es solo configuración; no hay código nuevo |

## Riesgos
1. Tiempo (4 días): si falla, se recorta en este orden: Fase 7 → renovaciones automáticas → recuperar contraseña → volcado JSON.
   Las fases 1, 3, 4, 5 y 6 son el núcleo.
2. Un cliente nuevo sin plan no puede reservar → por eso la fase 4 va antes de la demo.
3. El generador de horario debe respetar el bloqueo "último cupo" y los conflictos de profesor y sala.
4. Datos de ejemplo con contraseñas conocidas (`usuario123`): se mantienen para la demo y se avisa en el README.

## Resultado final (2026-11-30)
- 328 tests en verde con `mvn clean verify`; cobertura de líneas del paquete `service`: 94 % (mínimo 70 %).
- Probado en el JAR real: registro, compra, pago, reserva, correos en `data/outbox/`, calendario `.ics`, recuperar contraseña,
  horario (213 clases creadas para 4 semanas; el reinicio no duplica nada), permisos y reinicio con los datos intactos.
- Decisiones que se apartan del plan: renovación automática de facturas NO implementada (el cliente renueva desde "My plan" y recibe
  un aviso una semana antes); check-in de recepción NO implementado (la asistencia la sigue tomando el entrenador, regla 7);
  el pago del cliente es una simulación.

## Fase 9 — después de comparar con Wodify, Glofox y PushPress (2026-12-01)
Hecho: renuncia y consentimiento de datos al registrarse; check-in en recepción; renovación automática con aviso de
factura próxima y vencida; baja de la membresía (mantiene el acceso hasta el final); récords personales, marcas PR y
clasificación de HYROX y fuerza (solo quien lo elige). Pedido por el equipo en el mismo turno: el administrador cambia el
rol del personal, elimina personal (nunca un administrador, ni un entrenador con historial) y ve el historial de cada
entrenador. 436 tests en verde. No hecho: cobro con tarjeta real y reintentos de pago (fuera del temario), captación de
contactos y clase de prueba, informes de retención, comunicados masivos.
