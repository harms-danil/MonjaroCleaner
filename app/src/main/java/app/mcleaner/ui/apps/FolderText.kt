package app.mcleaner.ui.apps

import app.mcleaner.core.i18n.tr
import app.mcleaner.domain.AppFolder
import app.mcleaner.ui.common.Formatters

/** How an app's folder is described in «Проверка без папки». */
object FolderText {
    /**
     * «2 файла, 16 КБ». Without files the size is left out: `du` counts the subfolders themselves (4 КБ each), so an
     * empty tree would read «0 файлов, 16 КБ».
     */
    fun contents(f: AppFolder): String =
        if (f.files == 0) {
            tr("файлов нет (папка пустая или в ней только пустые папки)", "no files (the folder is empty or holds only empty folders)")
        } else {
            tr("${f.files} ${ruFiles(f.files)}, ${size(f.sizeKb)}", "${f.files} ${if (f.files == 1) "file" else "files"}, ${size(f.sizeKb)}")
        }

    private fun size(kb: Long) = if (kb < 1024) tr("$kb КБ", "$kb KB") else Formatters.kb(kb)

    private fun ruFiles(n: Int): String {
        val d = n % 10
        val dd = n % 100
        return when {
            dd in 11..14 -> "файлов"
            d == 1 -> "файл"
            d in 2..4 -> "файла"
            else -> "файлов"
        }
    }
}
