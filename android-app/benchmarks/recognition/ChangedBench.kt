package com.slesdrafts.slengine.vision.core
import com.slesdrafts.slengine.vision.TestAssets
import com.slesdrafts.slengine.vision.ReferenceMatcher
import kotlin.math.ceil

private fun fp(x: FrameAnalysisResult) = listOf(x.gameRect, x.isDraftScreen, x.isPickPhase, x.picks.map { listOf(it.matchedKey,it.matchScore,it.isLocked,it.isEmpty,it.isHidden,it.centerVector.contentHashCode()) }, x.bans.map{listOf(it.matchedKey,it.matchScore,it.isLocked,it.centerVector.contentHashCode())},x.detectedFirstPick,x.detectedTurnTeam,x.modeColorHint,x.mapTextVectors.map{it.contentHashCode()},x.diagnosticSummary)
fun main(){
 TestAssets.loadReferences()
 val names = listOf("phone-pick-gemgrab-empty.jpg", "phone-pick-gemgrab-hover-frank.jpg", "phone-pick-gemgrab-hover-bea.jpg", "phone-pick-gemgrab-hover-leon.jpg")
 val frames = names.map {
   val a=TestAssets.liveFrame(it)
   RgbaFrame().also{r->r.copyFromArgb(a.pixels,a.width,a.height)}
 }
 val hud=NormRect(1125.0/2000,0.0,875.0/2000,490.0/923)
 val a= mutableListOf<Long>(); val b=mutableListOf<Long>()
 val old=BaselineDraftFrameAnalyzer(ReferenceMatcher.engine).apply{occlusion=hud}
 val new=DraftFrameAnalyzer(ReferenceMatcher.engine).apply{occlusion=hud}
 var checks=0
 for(round in -20 until 50) for ((k,frame) in frames.withIndex()){
   var ra:FrameAnalysisResult; var rb:FrameAnalysisResult;var ta:Long;var tb:Long
   if((round+k)%2==0){
      var t=System.nanoTime();ra=old.analyze(frame);ta=System.nanoTime()-t
      t=System.nanoTime();rb=new.analyze(frame);tb=System.nanoTime()-t
   } else {
      var t=System.nanoTime();rb=new.analyze(frame);tb=System.nanoTime()-t
      t=System.nanoTime();ra=old.analyze(frame);ta=System.nanoTime()-t
   }
   check(fp(ra)==fp(rb)){"hover sequence mismatch round=$round fixture=${names[k]}"}
   checks++
   if(round>=0){a.add(ta);b.add(tb)}
 }
 fun p(x:List<Long>,q:Double)=x.sorted()[(ceil(x.size*q).toInt()-1).coerceAtLeast(0)]/1e6
 println("Same-draft changed-hover sequence (4 real fixtures, not recorded lock transitions) checks=$checks n=${a.size}; p50 ${p(a,.5)} -> ${p(b,.5)} ms x=${p(a,.5)/p(b,.5)}; p95 ${p(a,.95)} -> ${p(b,.95)} ms x=${p(a,.95)/p(b,.95)}")
}
