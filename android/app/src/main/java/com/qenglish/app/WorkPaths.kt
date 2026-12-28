package com.qenglish.app

/** Shared work-path definitions. Each path has its own pack, cloud resource and local namespace. */
object WorkPaths {
 data class Def(val asset:String,val resource:String,val storagePrefix:String,val eyebrow:String)
 val all=listOf(
  Def("inspection_path09.json","inspection-path","inspection09","IQC → NCR → SUPPLIER → EMAIL"),
  Def("investigation_path10.json","investigation-path","investigation10","EVIDENCE → ACTION → REVIEW"),
  Def("handoff_path11.json","handoff-path","handoff11","OQC → REPORT → MEETING → HANDOFF"),
  Def("systems_path12.json","systems-path","systems12","AUDIT → RESPONSE → IMPROVEMENT → REVIEW"))
}
