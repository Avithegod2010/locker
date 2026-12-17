package app.locker.vault.data

/** Pure parent/child traversal used to apply restore/delete to the whole subtree. */
internal object VaultTree {
    fun descendants(items: Collection<VaultItem>, roots: Collection<String>): Set<String> {
        val byParent = items.groupBy { it.parentId }
        val result = LinkedHashSet<String>()
        val queue = ArrayDeque<String>()
        roots.forEach { root ->
            byParent[root]?.forEach { child ->
                if (result.add(child.id)) queue.add(child.id)
            }
        }
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            byParent[id]?.forEach { child ->
                if (result.add(child.id)) queue.add(child.id)
            }
        }
        return result
    }
}
