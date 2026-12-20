package com.personalhealth.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.personalhealth.core.model.Kind
import com.personalhealth.core.designsystem.*
import androidx.compose.foundation.shape.RoundedCornerShape

enum class Symbol { Sun, Plan, People, Person, Water, Meal, Moon, Leaf, Sport, Care, Pill, Plus, Check, Clock, Arrow, Back, Down, Lock, Steps, Share, Import, Trash, Bell, History, Edit, Calendar, Flower, Chevron, Up, More, Eye, Book, Target, Search, Skip, Lightbulb, Phone, Message, Chat }
fun Kind.symbol() = when (this) {
    Kind.WATER -> Symbol.Water; Kind.MEAL -> Symbol.Meal; Kind.SLEEP -> Symbol.Moon; Kind.WAKE -> Symbol.Sun
    Kind.ACTIVITY -> Symbol.Steps; Kind.SPORT -> Symbol.Sport; Kind.DOSE -> Symbol.Pill
    Kind.VACCINE, Kind.VISIT -> Symbol.Care
    Kind.CUSTOM, Kind.OUTDOORS, Kind.PET -> Symbol.Leaf
    Kind.PERSONAL_CARE, Kind.MEDITATE, Kind.BREATHING, Kind.HOBBY -> Symbol.Flower
    Kind.DIET, Kind.MEAL_PREP -> Symbol.Meal
    Kind.WORKOUT, Kind.YOGA -> Symbol.Sport
    Kind.STRETCH, Kind.STAND -> Symbol.Steps
    Kind.POSTURE -> Symbol.Person
    Kind.EYE_BREAK -> Symbol.Eye
    Kind.FOCUS -> Symbol.Target
    Kind.EXAM, Kind.READ, Kind.STUDY, Kind.SCHOOL -> Symbol.Book
    Kind.ASSIGNMENT, Kind.JOURNAL -> Symbol.Edit
    Kind.CHECK_IN -> Symbol.People
    Kind.CHORES -> Symbol.Check
}

@Composable fun Glyph(symbol: Symbol, modifier: Modifier = Modifier, size: Dp = 22.dp, tint: Color = LocalContentColor.current, description: String? = null) {
    val spokenDescription = description?.let { appText(it) }
    val mirror = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl &&
        (symbol == Symbol.Back || symbol == Symbol.Chevron || symbol == Symbol.Arrow || symbol == Symbol.Skip)
    Canvas(modifier.size(size).then(if (spokenDescription == null) Modifier else Modifier.semantics { contentDescription = spokenDescription })) {
        val scale = this.size.minDimension / 24f
        withTransform({
            if (mirror) { translate(left = this@Canvas.size.width); scale(-1f, 1f, Offset.Zero) }
            scale(scale, scale, Offset.Zero)
        }) {
            val pen = Stroke(1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun line(x: Int, y: Int, a: Int, b: Int) = drawLine(tint, Offset(x.toFloat(),y.toFloat()),Offset(a.toFloat(),b.toFloat()),pen.width,StrokeCap.Round)
            fun path(builder: Path.() -> Unit) = drawPath(Path().apply(builder), tint, style = pen)
            fun circle(x: Int, y: Int, r: Float) = drawCircle(tint,r,Offset(x.toFloat(),y.toFloat()),style=pen)
            when (symbol) {
                Symbol.Sun -> { circle(12,12,4f); repeat(8) { rotate(it*45f,Offset(12f,12f)){ line(12,2,12,4) } } }
                Symbol.Plan, Symbol.Calendar -> { path { moveTo(4f,7f); quadraticTo(4f,5f,6f,5f); lineTo(18f,5f); quadraticTo(20f,5f,20f,7f); lineTo(20f,19f); quadraticTo(20f,21f,18f,21f); lineTo(6f,21f); quadraticTo(4f,21f,4f,19f); close() };line(8,3,8,7);line(16,3,16,7);line(4,10,20,10);line(8,15,12,15) }
                Symbol.People, Symbol.Person -> { val x=if(symbol==Symbol.People) 9 else 12; circle(x,8,3f);path { moveTo(x-6f,20f); cubicTo(x-6f,12f,x+6f,12f,x+6f,20f) };if(symbol==Symbol.People){path { moveTo(16f,5f);cubicTo(21f,5f,21f,11f,16f,11f) };path{moveTo(17f,14f);quadraticTo(22f,15f,21f,20f)} } }
                Symbol.Water -> path { moveTo(12f,3f);cubicTo(10f,7f,5f,12f,5f,15f);cubicTo(5f,23f,19f,23f,19f,15f);cubicTo(19f,12f,14f,6f,12f,3f);close() }
                Symbol.Meal -> { line(6,3,6,9);line(9,3,9,9);line(12,3,12,9);path{moveTo(6f,9f);quadraticTo(9f,15f,12f,9f)};line(9,12,9,21);path{moveTo(18f,21f);lineTo(18f,3f);quadraticTo(13f,9f,15f,13f);lineTo(18f,13f)} }
                Symbol.Moon -> path{moveTo(18f,16f);cubicTo(10f,18f,7f,10f,10f,4f);cubicTo(0f,8f,4f,21f,13f,21f);quadraticTo(18f,21f,21f,15f);close()}
                Symbol.Leaf -> {path{moveTo(4f,17f);cubicTo(1f,6f,13f,7f,20f,3f);cubicTo(20f,14f,16f,20f,6f,18f)};line(4,21,14,11)}
                Symbol.Steps -> {rotate(-22f,Offset(8f,13f)){drawOval(tint,Offset(5f,5f),Size(5f,9f),style=pen);line(8,17,8,19)};rotate(18f,Offset(16f,10f)){drawOval(tint,Offset(14f,2f),Size(5f,9f),style=pen);line(17,14,17,16)}}
                Symbol.Sport -> {circle(12,12,8f);path{moveTo(6f,6f);quadraticTo(16f,9f,18f,18f)};path{moveTo(18f,6f);quadraticTo(9f,10f,6f,18f)}}
                Symbol.Care -> {circle(12,12,9f);line(12,8,12,16);line(8,12,16,12)}
                Symbol.Pill -> rotate(-42f,Offset(12f,12f)){drawRoundRect(tint,Offset(3f,7f),Size(18f,10f),androidx.compose.ui.geometry.CornerRadius(5f),style=pen);line(12,7,12,17)}
                Symbol.Plus -> { line(12,5,12,19); line(5,12,19,12) }
                Symbol.Check -> { line(4,12,9,17); line(9,17,20,6) }
                Symbol.Clock,Symbol.History -> {circle(12,12,8.5f);line(12,7,12,12);line(12,12,16,14)}
                Symbol.Arrow -> {line(4,12,20,12);line(14,6,20,12);line(14,18,20,12)}
                Symbol.Skip -> { path { moveTo(5f,5f); lineTo(14f,12f); lineTo(5f,19f) }; line(18,5,18,19) }
                Symbol.Back -> {line(4,12,19,12);line(4,12,10,6);line(4,12,10,18)}
                Symbol.More -> for(x in listOf(5f,12f,19f)) drawCircle(tint,1.6f,Offset(x,12f))
                Symbol.Chevron -> {line(9,6,15,12);line(15,12,9,18)}
                Symbol.Up -> {line(6,15,12,9);line(12,9,18,15)}
                Symbol.Down -> {line(6,9,12,15);line(12,15,18,9)}
                Symbol.Lock -> {drawRoundRect(tint,Offset(5f,10f),Size(14f,11f),androidx.compose.ui.geometry.CornerRadius(2f),style=pen);path{moveTo(8f,10f);lineTo(8f,7f);cubicTo(8f,1f,16f,1f,16f,7f);lineTo(16f,10f)}}
                Symbol.Share -> {line(12,16,12,3);line(7,8,12,3);line(12,3,17,8);path{moveTo(5f,13f);lineTo(5f,20f);lineTo(19f,20f);lineTo(19f,13f)}}
                Symbol.Import -> {line(12,3,12,16);line(7,11,12,16);line(12,16,17,11);path{moveTo(5f,15f);lineTo(5f,20f);lineTo(19f,20f);lineTo(19f,15f)}}
                Symbol.Trash -> {line(4,6,20,6);line(9,3,15,3);path{moveTo(6f,9f);lineTo(7f,20f);lineTo(17f,20f);lineTo(18f,9f)}}
                Symbol.Bell -> {path{moveTo(4f,17f);quadraticTo(7f,15f,7f,9f);cubicTo(7f,2f,17f,2f,17f,9f);quadraticTo(17f,15f,20f,17f);close()};line(10,21,14,21)}
                Symbol.Edit -> {path{moveTo(4f,20f);lineTo(5f,15f);lineTo(16f,4f);lineTo(20f,8f);lineTo(9f,19f);close()};line(14,6,18,10)}
                Symbol.Eye -> { path { moveTo(2f,12f); cubicTo(7f,3f,17f,3f,22f,12f); cubicTo(17f,21f,7f,21f,2f,12f); close() }; circle(12,12,3f) }
                Symbol.Search -> { circle(10,10,6.5f); line(15,15,21,21) }
                Symbol.Target -> { circle(12,12,9f); circle(12,12,4f) }
                Symbol.Lightbulb -> { path { moveTo(12f,3f); quadraticTo(8f,3f,6f,7f); quadraticTo(5f,10f,7f,14f); quadraticTo(9f,19f,12f,21f); quadraticTo(15f,19f,17f,14f); quadraticTo(19f,10f,18f,7f); quadraticTo(16f,3f,12f,3f); close() }; line(11,14,13,19); line(10,18,14,18) }
                Symbol.Phone -> { path { moveTo(7f,3f); lineTo(5f,3f); quadraticTo(3f,3f,3f,5f); cubicTo(3f,14f,10f,21f,19f,21f); quadraticTo(21f,21f,21f,19f); lineTo(21f,17f); quadraticTo(21f,16f,20f,16f); lineTo(16f,15f); quadraticTo(15f,15f,14f,16f); lineTo(12f,18f); quadraticTo(7f,16f,6f,12f); lineTo(8f,10f); quadraticTo(9f,9f,9f,8f); lineTo(8f,4f); quadraticTo(8f,3f,7f,3f); close() } }
                Symbol.Message, Symbol.Chat -> { path { moveTo(5f,4f); quadraticTo(3f,4f,3f,6f); lineTo(3f,16f); quadraticTo(3f,18f,5f,18f); lineTo(7f,18f); lineTo(7f,22f); lineTo(12f,18f); lineTo(19f,18f); quadraticTo(21f,18f,21f,16f); lineTo(21f,6f); quadraticTo(21f,4f,19f,4f); close() }; line(7,9,17,9); line(7,13,14,13) }
                Symbol.Book -> { path { moveTo(3f,5f); quadraticTo(8f,4f,12f,7f); quadraticTo(16f,4f,21f,5f); lineTo(21f,18f); quadraticTo(16f,17f,12f,20f); quadraticTo(8f,17f,3f,18f); close() }; line(12,7,12,20) }
                Symbol.Flower -> repeat(4) { rotate(it*90f,Offset(12f,12f)){path{moveTo(12f,12f);cubicTo(3f,11f,4f,2f,10f,3f);quadraticTo(14f,4f,12f,12f)}} }
            }
        }
    }
}

@Composable fun IconTile(symbol: Symbol, size: Dp = 40.dp) {
    val scheme = MaterialTheme.colorScheme
    val (light, ink) = when(symbol) {
        Symbol.Water, Symbol.Moon -> Color(0xFFCDE8FF) to Color(0xFF174EA8)
        Symbol.Meal, Symbol.Sun -> Color(0xFFFFE4C8) to Color(0xFF9A480C)
        Symbol.Care, Symbol.Pill, Symbol.People, Symbol.Lightbulb -> Color(0xFFE3D7FF) to Color(0xFF5D369E)
        else -> Color(0xFFDEF3C6) to Color(0xFF386121)
    }
    val dark = scheme.surface.luminance() < .4f
    Box(Modifier.size(size).background(if(dark) ink.copy(alpha=.45f) else light,RoundedCornerShape(32)), contentAlignment=Alignment.Center) {
        Glyph(symbol, size = size * .54f, tint = if(dark) light else ink)
    }
}


fun Kind.art(): Form = when(this) {
    Kind.WATER -> Form.Water; Kind.ACTIVITY -> Form.Move; Kind.MEAL -> Form.Meal; Kind.SLEEP -> Form.Sleep
    Kind.WAKE -> Form.Wake; Kind.SPORT -> Form.Sport; Kind.CUSTOM -> Form.Custom
    Kind.VACCINE, Kind.DOSE, Kind.VISIT, Kind.CHECK_IN -> Form.Care
    Kind.WORKOUT, Kind.YOGA -> Form.Sport
    Kind.STRETCH, Kind.STAND, Kind.OUTDOORS -> Form.Move
    Kind.DIET, Kind.MEAL_PREP -> Form.Meal
    Kind.EXAM, Kind.ASSIGNMENT, Kind.EYE_BREAK, Kind.POSTURE, Kind.FOCUS, Kind.STUDY, Kind.BREATHING, Kind.MEDITATE -> Form.Orbit
    Kind.PERSONAL_CARE, Kind.JOURNAL, Kind.READ, Kind.HOBBY, Kind.SCHOOL, Kind.CHORES, Kind.PET -> Form.Custom
}
