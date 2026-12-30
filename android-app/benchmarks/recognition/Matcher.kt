package com.slesdrafts.slengine.vision
object ReferenceMatcher {
    val engine=ReferenceEngine()
    fun loadFromJsonText(a:String?, b:String?) { a?.let { engine.loadRef(it) }; b?.let { engine.loadStandard(it) } }
}
class ArgbFrameBuffer { var pixels= IntArray(0); var width=0; var height=0 }
