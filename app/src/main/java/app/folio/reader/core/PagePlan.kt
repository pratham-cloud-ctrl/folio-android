package app.folio.reader.core

import java.util.UUID

/** [sourcePage] always identifies the zero-based page in the untouched source PDF. */
data class PlannedPage(val sourcePage:Int,val rotation:Int=0,val id:String=UUID.randomUUID().toString())

data class PagePlan(val pages:List<PlannedPage>) {
    fun validated(sourceCount:Int):PagePlan {
        require(pages.size in 1..MaxPages) { "Keep between 1 and $MaxPages pages in the new copy." }
        require(pages.all { it.sourcePage in 0 until sourceCount }) { "A page no longer belongs to this document." }
        require(pages.all { it.rotation in listOf(0,90,180,270) }) { "Page rotation must use quarter turns." }
        require(pages.all { it.id.isNotBlank() } && pages.map { it.id }.distinct().size==pages.size) { "Each page copy needs a unique identity." }
        return this
    }
    fun moveEarlier(selected:Set<String>):PagePlan {
        val order=pages.toMutableList()
        for(index in 1..order.lastIndex) if(order[index].id in selected && order[index-1].id !in selected) {
            val previous=order[index-1]; order[index-1]=order[index]; order[index]=previous
        }
        return copy(pages=order)
    }
    fun moveLater(selected:Set<String>):PagePlan {
        val order=pages.toMutableList()
        for(index in order.lastIndex-1 downTo 0) if(order[index].id in selected && order[index+1].id !in selected) {
            val next=order[index+1]; order[index+1]=order[index]; order[index]=next
        }
        return copy(pages=order)
    }
    fun rotate(selected:Set<String>)=copy(pages=pages.map { if(it.id in selected) it.copy(rotation=(it.rotation+90)%360) else it })
    fun duplicate(selected:Set<String>):PagePlan {
        require(pages.size+pages.count { it.id in selected }<=MaxPages) { "The new copy can contain at most $MaxPages pages." }
        return copy(pages=pages.flatMap { if(it.id in selected) listOf(it,it.copy(id=UUID.randomUUID().toString())) else listOf(it) })
    }
    fun delete(selected:Set<String>):PagePlan {
        val remaining=pages.filterNot { it.id in selected }
        require(remaining.isNotEmpty()) { "Keep at least one page." }
        return copy(pages=remaining)
    }
    fun changedFrom(sourceCount:Int)=pages.size!=sourceCount || pages.withIndex().any { (index,page) -> page.sourcePage!=index || page.rotation!=0 }

    companion object {
        const val MaxPages=2500
        fun original(count:Int):PagePlan {
            require(count in 1..MaxPages) { "Visual organization supports 1–$MaxPages pages." }
            return PagePlan(List(count) { PlannedPage(it) })
        }
    }
}
