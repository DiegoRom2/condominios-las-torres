/*
 * Ventanas propias para confirmar y avisar, en lugar de confirm() y alert() del navegador,
 * que solo dicen "Aceptar" y no se pueden adaptar.
 *
 * - Un formulario con data-confirmar="¿Seguro…?" pregunta antes de enviarse.
 *   data-boton-confirmar cambia el texto del botón (por ejemplo "Registrar" o "Anular")
 *   y data-peligro="true" lo pinta en rojo.
 * - Un elemento con data-ventana-aviso se muestra como ventana al cargar la página
 *   (por ejemplo "Ingresa un dato válido"); data-titulo le pone título.
 */
(function () {
    'use strict';

    function abrir(opciones) {
        return new Promise(function (resolver) {
            const ventana = document.createElement('dialog');
            ventana.className = 'ventana';

            const titulo = document.createElement('h2');
            titulo.textContent = opciones.titulo || 'Confirmar';
            const mensaje = document.createElement('p');
            mensaje.textContent = opciones.mensaje;

            const botones = document.createElement('div');
            botones.className = 'botones';
            const aceptar = document.createElement('button');
            aceptar.type = 'button';
            aceptar.className = 'boton' + (opciones.peligro ? ' boton-peligro-lleno' : '');
            aceptar.textContent = opciones.aceptar || 'Aceptar';
            if (!opciones.soloAceptar) {
                const cancelar = document.createElement('button');
                cancelar.type = 'button';
                cancelar.className = 'boton boton-secundario';
                cancelar.textContent = 'Cancelar';
                cancelar.addEventListener('click', function () { cerrar(false); });
                botones.appendChild(cancelar);
            }
            aceptar.addEventListener('click', function () { cerrar(true); });
            botones.appendChild(aceptar);

            ventana.append(titulo, mensaje, botones);
            // Esc o clic fuera de la ventana = cancelar
            ventana.addEventListener('cancel', function (e) { e.preventDefault(); cerrar(false); });
            ventana.addEventListener('click', function (e) { if (e.target === ventana) { cerrar(false); } });
            document.body.appendChild(ventana);
            ventana.showModal();
            aceptar.focus();

            function cerrar(respuesta) {
                ventana.close();
                ventana.remove();
                resolver(respuesta);
            }
        });
    }

    document.addEventListener('submit', function (e) {
        const formulario = e.target;
        if (!formulario.matches('form[data-confirmar]') || formulario.dataset.confirmado) {
            return;
        }
        e.preventDefault();
        abrir({
            titulo: formulario.dataset.tituloConfirmar || 'Confirmar',
            mensaje: formulario.dataset.confirmar,
            aceptar: formulario.dataset.botonConfirmar || 'Aceptar',
            peligro: formulario.dataset.peligro === 'true'
        }).then(function (si) {
            if (si) {
                formulario.dataset.confirmado = 'si';
                formulario.submit();
            }
        });
    });

    document.addEventListener('DOMContentLoaded', function () {
        document.querySelectorAll('[data-ventana-aviso]').forEach(function (aviso) {
            abrir({ titulo: aviso.dataset.titulo || 'Aviso', mensaje: aviso.textContent.trim(), soloAceptar: true });
        });
    });

    window.Ventanas = { abrir: abrir };
})();
