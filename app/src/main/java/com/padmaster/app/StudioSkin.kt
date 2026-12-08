package com.padmaster.app

import android.content.Context
import android.graphics.*
import android.graphics.drawable.*
import android.content.res.ColorStateList
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.widget.TextView
import kotlin.math.*

/** Native renderer based on Main.dc.html. No browser or WebView. */
object StudioSkin {
    @JvmStatic fun logo(t: TextView) {
        val word = SpannableString("PadMaster")
        word.setSpan(ForegroundColorSpan(0xff7ad7ff.toInt()),3,9,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        t.text=word
        t.typeface=Typeface.create("sans-serif",Typeface.BOLD)
        t.letterSpacing=-0.02f
    }
    @JvmStatic fun surface(ctx:Context, fill:Int, edge:Int, radius:Int): GradientDrawable {
        val d=GradientDrawable()
        d.setColor(fill)
        d.cornerRadius=radius*ctx.resources.displayMetrics.density
        if(edge!=0) d.setStroke(max(1,ctx.resources.displayMetrics.density.roundToInt()),edge)
        return d
    }
    @JvmStatic fun tab(ctx:Context, selected:Boolean): Drawable {
        val density=ctx.resources.displayMetrics.density
        val base=surface(ctx,if(selected) 0xff2a2e3a.toInt() else 0xff16181f.toInt(),0,12)
        if(!selected) return base
        val line=surface(ctx,0xff7ad7ff.toInt(),0,2)
        val layer=LayerDrawable(arrayOf(base,line))
        layer.setLayerGravity(1,android.view.Gravity.BOTTOM)
        layer.setLayerHeight(1,(2*density).roundToInt())
        layer.setLayerInset(1,(10*density).roundToInt(),0,(10*density).roundToInt(),0)
        return layer
    }
    private fun alpha(c:Int,a:Int)=Color.argb(a,Color.red(c),Color.green(c),Color.blue(c))
    @JvmStatic fun pad(canvas:Canvas,w:Float,h:Float,d:Float,name:String,led:Int,active:Boolean,remaining:Float,pressed:Boolean,empty:Boolean) {
        if(w<24*d||h<24*d)return
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        val shift=if(pressed||active)3*d else 0f
        val x=8*d
        val rect=RectF(x,8*d+shift,w-x,h-10*d+shift)
        val radius=10*d
        val color=if(empty)0xff33363e.toInt() else led
        p.color=0xff0a0a0c.toInt()
        canvas.drawRoundRect(RectF(rect.left,rect.top+4*d,rect.right,rect.bottom+4*d),radius,radius,p)
        p.color=color
        if(!empty)p.setShadowLayer((if(active)15 else 7)*d,0f,0f,alpha(color,if(active)230 else 150))
        canvas.drawRoundRect(rect,radius,radius,p)
        p.clearShadowLayer()
        val inside=RectF(rect.left+2*d,rect.top+2*d,rect.right-2*d,rect.bottom-2*d)
        p.color=0xff141416.toInt()
        canvas.drawRoundRect(inside,8*d,8*d,p)
        if(active){
            p.shader=RadialGradient(rect.centerX(),rect.bottom, max(rect.width(),rect.height())*.85f,intArrayOf(alpha(color,110),alpha(color,18),alpha(color,0)),null,Shader.TileMode.CLAMP)
            canvas.drawRoundRect(inside,8*d,8*d,p)
            p.shader=null
        }
        p.style=Paint.Style.STROKE;p.strokeWidth=d
        p.color=0xff222226.toInt()
        canvas.drawRoundRect(inside,8*d,8*d,p)
        p.style=Paint.Style.FILL
        p.color=0x18ffffff
        canvas.drawRoundRect(inside.left+8*d,inside.top+2*d,inside.right-8*d,inside.top+3*d,1*d,1*d,p)
        if(empty)return
        p.color=led;p.textSize=14*d;p.typeface=Typeface.create("sans-serif-medium",Typeface.BOLD)
        val available=max(1f,inside.width()-24*d)
        var title=name
        if(p.measureText(title)>available){
            val n=p.breakText(title,true,max(1f,available-p.measureText("…")),null)
            title=title.take(n)+"…"
        }
        canvas.drawText(title,inside.left+12*d,inside.top+12*d-p.ascent(),p)
        if(active){
            val left=inside.left+12*d
            val right=inside.right-12*d
            val bottom=inside.bottom-12*d
            if(right>left){
                p.color=alpha(led,35)
                canvas.drawRoundRect(left,bottom-6*d,right,bottom,3*d,3*d,p)
                p.color=led
                canvas.drawRoundRect(left,bottom-6*d,left+(right-left)*remaining.coerceIn(0f,1f),bottom,3*d,3*d,p)
            }
        }
    }
}
