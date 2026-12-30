package com.slesdrafts.slengine.vision.core
import com.slesdrafts.slengine.vision.TestAssets
import com.slesdrafts.slengine.vision.ReferenceMatcher
import java.io.File
import kotlin.random.Random
import kotlin.math.ceil

private fun fingerprint(x: FrameAnalysisResult): List<Any?> = listOf(
    x.gameRect,x.isDraftScreen,x.isBanPhase,x.isPickPhase,x.picks.map{ listOf(it.isEmpty,it.isLocked,it.teamColorRatio,it.greenRatio,it.matchedKey,it.matchScore,it.centerVector.contentHashCode(),it.isHidden) },
    x.bans.map{ listOf(it.isEmpty,it.isLocked,it.redBadgeRatio,it.matchedKey,it.matchScore,it.centerVector.contentHashCode()) },
    x.detectedFirstPick,x.detectedTurnTeam,x.modeColorHint,x.mapHeaderNormalizedRect,x.blueNameNormalizedRects,x.mapTextVectors.map{it.contentHashCode()},x.diagnosticSummary,x.isTransientFlash,
    x.areas?.let { listOf(it.picks,it.bans,it.map) },x.hasBanHeader
)

private data class Fixture(val name:String,val frame:RgbaFrame,val hud:NormRect?)
private fun stats(label:String, a: List<Long>, b:List<Long>) {
    fun p(x:List<Long>, q:Double)=x.sorted()[(ceil(x.size*q).toInt()-1).coerceAtLeast(0)]/1e6
    val a50=p(a,.5);val b50=p(b,.5);val a95=p(a,.95);val b95=p(b,.95)
    println("$label n=${a.size} baseline p50=${"%.3f".format(a50)}ms p95=${"%.3f".format(a95)}ms candidate p50=${"%.3f".format(b50)}ms p95=${"%.3f".format(b95)}ms x50=${"%.3f".format(a50/b50)} x95=${"%.3f".format(a95/b95)}")
}
fun main(args:Array<String>) {
    TestAssets.loadReferences()
    val e=ReferenceMatcher.engine
    println("refs=${e.referenceCount}")
    val hud=mapOf(
      "phone-wide-pick-brawlball-centerstage.jpg" to NormRect(1043.0/2000,645.0/923,942.0/2000,270.0/923),
      "ipad-pick-brawlball-centerstage-shellyban.jpg" to NormRect(5.0/2000,352.0/1335,670.0/2000,423.0/1335),
      "phone-pick6-brawlball-pinballdreams-hud.jpg" to NormRect(1255.0/2000,130.0/923,745.0/2000,420.0/923),
      "phone-pick4-hotzone-parallelplays-hud.jpg" to NormRect(1240.0/2000,155.0/923,760.0/2000,425.0/923),
      "phone-pick4-knockout-bellesrock-hud.jpg" to NormRect(1260.0/2000,275.0/923,740.0/2000,410.0/923)
    )
    val f=TestAssets.screensDir.listFiles()!!.filter{it.extension=="jpg"}.sortedBy{it.name}.map {
      val a=TestAssets.liveFrame(it.name)
      Fixture(it.name,RgbaFrame().also{r->r.copyFromArgb(a.pixels,a.width,a.height)},hud[it.name])
    }
    val rng=Random(37)
    var checks=0
    // Exact vector equality even on odd crop bounds, edge clipping, and widths smaller than cells.
    for(s in f) repeat(200) {
        val x0=rng.nextDouble(-5.0,s.frame.width.toDouble()+5.0)
        val y0=rng.nextDouble(-5.0,s.frame.height.toDouble()+5.0)
        val x1=x0+rng.nextDouble(-4.0,240.0); val y1=y0+rng.nextDouble(-4.0,240.0)
        check(BaselineDraftFrameAnalyzer.extractFeatureVector(s.frame,x0,y0,x1,y1).contentEquals(DraftFrameAnalyzer.extractFeatureVector(s.frame,x0,y0,x1,y1))) {"vector mismatch ${s.name}"}
        check(BaselineDraftFrameAnalyzer.extractMapTextVector(s.frame,x0,y0,x1,y1).contentEquals(DraftFrameAnalyzer.extractMapTextVector(s.frame,x0,y0,x1,y1))) {"map vector mismatch ${s.name}"}
        checks++
    }
    val aCold=mutableListOf<Long>();val bCold=mutableListOf<Long>()
    val aWarm=mutableListOf<Long>();val bWarm=mutableListOf<Long>()
    var frames=0
    val rounds=args.firstOrNull()?.toInt()?:10
    for(round in -4 until rounds) {
        for(s in f.shuffled(rng)) {
            val old=BaselineDraftFrameAnalyzer(e).apply{occlusion=s.hud}
            val new=DraftFrameAnalyzer(e).apply{occlusion=s.hud}
            for(k in 0..2) {
                var ra:FrameAnalysisResult
                var rb:FrameAnalysisResult
                var ta:Long; var tb:Long
                if((round+k)%2==0) {
                  var t=System.nanoTime();ra=old.analyze(s.frame);ta=System.nanoTime()-t
                  t=System.nanoTime();rb=new.analyze(s.frame);tb=System.nanoTime()-t
                } else {
                  var t=System.nanoTime();rb=new.analyze(s.frame);tb=System.nanoTime()-t
                  t=System.nanoTime();ra=old.analyze(s.frame);ta=System.nanoTime()-t
                }
                check(fingerprint(ra)==fingerprint(rb)) {"frame mismatch ${s.name} round=$round cache=$k"}
                frames++
                if(round>=0) {if(k==0){aCold.add(ta);bCold.add(tb)}else{aWarm.add(ta);bWarm.add(tb)}}
            }
        }
        if(round>=0 && round%2==0) println("round $round done")
    }
    println("exact crop vectors=$checks; all matched frames=$frames; fixtures=${f.size}")
    stats("Fresh analyzer",aCold,bCold)
    stats("Cached analyzer",aWarm,bWarm)
}
