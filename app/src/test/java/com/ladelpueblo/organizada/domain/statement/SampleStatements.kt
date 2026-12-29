package com.ladelpueblo.organizada.domain.statement

/**
 * Made-up statements with the layout of the real ones. `60:` is where a text starts and `500>:` where it ends.
 */
private val PIECE = Regex("(\\d+)(>?):(.*?)(?=\\s+\\d+>?:|$)")
const val LETTER_WIDTH = 4f

class Placed(val text: String, val left: Float)

fun placed(line: String): List<Placed> = PIECE.findAll(line).map {
    val (at, isRight, text) = it.destructured
    Placed(text, if (isRight.isEmpty()) at.toFloat() else at.toFloat() - text.length * LETTER_WIDTH)
}.toList()

fun linesOf(sample: String): List<TextLine> = sample.trimIndent().lines().filter { it.isNotBlank() }.map { line ->
    TextLine(placed(line).flatMap { piece ->
        Regex("\\S+").findAll(piece.text).map { word ->
            val left = piece.left + word.range.first * LETTER_WIDTH
            Word(word.value, left, left + word.value.length * LETTER_WIDTH)
        }
    })
}

const val BBVA_SAMPLE = """
60:Tarjetas de Crédito
60:Visa Signature cuenta 0123456789 480:CONSOLIDADO
80:CIERRE ACTUAL 180:VENCIMIENTO ACTUAL 290:SALDO ACTUAL $ 390:SALDO ACTUAL U${'$'}S 500:PAGO MÍNIMO $
80:30-Dic-26 180:08-Ene-27 290:151.000,00 390:10,00 500:20.000,00
60:SALDO ANTERIOR 500>:90.000,00 573>:5,00
60:SU PAGO EN PESOS 500>:-90.000,00
60:TOTAL CONSUMOS DE ANA PRUEBA 500>:150.000,00 573>:10,00
60:SALDO ACTUAL 500>:151.000,00 573>:10,00
40:Banco BBVA Argentina S.A. - IVA Responsable Inscripto
170:CIERRE ANTERIOR 260:VENCIMIENTO ANTERIOR 380:PRÓXIMO CIERRE 480:PRÓXIMO VENCIMIENTO
60:Otros períodos
170:26-Nov-26 260:09-Dic-26 380:28-Ene-27 480:08-Feb-27
520:DETALLE
60:Sus pagos y ajustes realizados
60:FECHA 113:DESCRIPCIÓN 380:NRO. CUPÓN 500>:PESOS 573>:DÓLARES
60:09-Dic-26 113:SU PAGO EN USD 573>:-5,00
60:09-Dic-26 113:SU PAGO EN PESOS 500>:-90.000,00
60:09-Dic-26 113:CR.RG 5617 30% M 500>:-2.000,00
60:10-Dic-26 113:AJUSTE A FAVOR 500>:-1.000,00
60:Consumos Ana Prueba
60:FECHA 113:DESCRIPCIÓN 380:NRO. CUPÓN 500>:PESOS 573>:DÓLARES
60:18-Oct-26 113:MERPAGO*ZAPATERIAPASO C.03/03 399:111111 500>:30.000,00
60:04-Dic-26 113:LIBRERIA SUR 12345678 387 399:222222 500>:20.000,00
430:Sobre (000001) 1 de 1 / Página 1 de 2
60:FECHA 113:DESCRIPCIÓN 380:NRO. CUPÓN 500>:PESOS 573>:DÓLARES
60:12-Dic-26 113:GOOGLE *Curso USD 10,00 399:333333 573>:10,00
113:TOTAL CONSUMOS DE ANA PRUEBA 500>:50.000,00 573>:10,00
60:Consumos Luz Prueba
60:FECHA 113:DESCRIPCIÓN 380:NRO. CUPÓN 500>:PESOS 573>:DÓLARES
60:20-Dic-26 113:SUPER DEL BARRIO 399:444444 500>:62.300,00
40:Banco BBVA Argentina S.A. - IVA Responsable Inscripto
60:21-Dic-26 113:CLUB DEL BARRIO 11/2 399:000001 500>:37.700,00
113:TOTAL CONSUMOS DE LUZ PRUEBA 500>:100.000,00 573>:0,00
60:Impuestos, cargos e intereses
60:FECHA 113:DESCRIPCIÓN 500>:PESOS 573>:DÓLARES
60:30-Dic-26 113:IMPUESTO DE SELLOS $ 500>:1.500,00
60:30-Dic-26 113:DB.RG 5617 30% ( 10000,00 ) 500>:2.500,00
113:SALDO ACTUAL 500>:151.000,00 573>:10,00
60:Legales y avisos
60:30-Dic-26 113:un aviso que termina en 500>:1.000,00
"""

const val MERCADO_PAGO_SAMPLE = """
480:Tarjeta de crédito
66:Saldo del periodo anterior 370:$ 420>:10.000,00
70:Total a pagar 360:$ 420>:61.000,00 490:US$ 560>:4,00
50:Composición del saldo del periodo anterior
40:Fecha 82:Descripción 484>:Pesos 560>:Dólares
40:5/dic 82:Total a pagar del periodo anterior 420:$ 484>:80.000,00
40:11/dic 82:Débito automático de tarjeta 420:-$ 484>:70.000,00
40:Subtotal 420:$ 484>:10.000,00 510:US$ 560>:0,00
50:Consumos
32:Con tarjeta virtual
40:Fecha 82:Descripción 294:Cuota 345:Operación 484>:Pesos 560>:Dólares
40:26/dic 82:MERPAGO*FERRETERIA 350:803933 420:$ 484>:58.000,00
40:6/ene 82:Zapatería Paso 294:3 de 3 350:803934 420:$ 484>:5.000,00
40:Subtotal 420:$ 484>:63.000,00 510:US$ 560>:0,00
32:Con tarjeta física
40:Fecha 82:Descripción 294:Cuota 345:Operación 484>:Pesos 560>:Dólares
40:2/ene 82:Curso online 350:803935 520:US$ 560>:4,00
50:Impuestos e intereses1
40:Fecha 82:Descripción 484>:Pesos 560>:Dólares
40:5/ene 82:Impuesto al sello 420:$ 484>:1.000,00
50:Pagos anticipados
40:Fecha 82:Descripción 484>:Pesos 560>:Dólares
40:3/ene 82:Pago desde la app 420:-$ 484>:4.000,00
32:DETALLE DE MOVIMIENTOS
50:Ajustes y devoluciones
40:Fecha 82:Descripción 294:Cuota 345:Operación 484>:Pesos 560>:Dólares
40:16/dic 82:Reembolso de MERPAGO*ALGO 294:1 de 3 352:142172 420:-$ 484>:9.000,00
40:Subtotal 420:-$ 484>:9.000,00 510:US$ 560>:0,00
32:INFORMACIÓN ADICIONAL
56:Cierre actual 180:5 de enero 300:Vencimiento actual 440:10 de enero
56:Cierre próximo 180:5 de febrero 300:Vencimiento próximo 440:10 de febrero
32:Contactate desde la app de Mercado Pago
"""
