package com.gituploader.app.ui.components

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit

val LocalLang = staticCompositionLocalOf { "en" }

/** Arabic UI texts. Anything missing simply stays in English. */
object Tr {
    private val ar: Map<String, String> = mapOf(
        // navigation & tabs
        "Files" to "الملفات", "Editor" to "المحرر", "Search" to "بحث", "Changes" to "التغييرات", "GitHub" to "GitHub", "Actions" to "الإجراءات",
        "Commits" to "الـCommits", "Pull requests" to "طلبات الدمج", "Issues" to "المشاكل", "Branches" to "الفروع", "Releases" to "الإصدارات", "About" to "حول", "Manage" to "إدارة",
        "Repositories" to "المستودعات", "Settings" to "الإعدادات", "Notifications" to "الإشعارات", "Gists" to "Gists",
        // generic buttons
        "Cancel" to "إلغاء", "Close" to "إغلاق", "Create" to "إنشاء", "Delete" to "حذف", "Save" to "حفظ", "Done" to "تم", "Retry" to "إعادة المحاولة", "Open" to "فتح",
        "Edit" to "تعديل", "Remove" to "إزالة", "Copy path" to "نسخ المسار", "Download" to "تحميل", "Install" to "تثبيت", "Submit" to "إرسال", "Discard" to "تجاهل التغييرات",
        "Keep" to "إبقاء", "Overwrite" to "استبدال", "Sign out" to "تسجيل الخروج", "Sign In" to "تسجيل الدخول", "Name" to "الاسم", "Title" to "العنوان", "Description" to "الوصف",
        "Run" to "تشغيل", "Replace" to "استبدال", "Review" to "مراجعة", "Merge" to "دمج", "Comment" to "تعليق", "Publish" to "نشر", "Invite" to "دعوة", "Switch" to "تبديل", "Fork" to "Fork",
        "Undo" to "تراجع", "Clear" to "مسح", "Go" to "اذهب", "Compare" to "مقارنة", "History" to "السجل", "Root" to "الجذر", "New" to "جديد", "Loading…" to "جارٍ التحميل…",
        // repository list
        "New Repo" to "مستودع جديد", "Search repositories…" to "ابحث في المستودعات…", "All" to "الكل", "Public" to "عام", "Private" to "خاص", "Forks" to "Forks", "Archived" to "مؤرشف",
        "★ Favorites" to "★ المفضلة", "Open on GitHub" to "فتح على GitHub", "Copy clone URL" to "نسخ رابط الاستنساخ", "Delete repository…" to "حذف المستودع…",
        "Save for offline use" to "حفظ للعمل بدون إنترنت", "Update offline copy" to "تحديث النسخة المحلية", "Remove offline copy" to "حذف النسخة المحلية",
        "Create New Repository" to "إنشاء مستودع جديد", "Repository Name" to "اسم المستودع", "Private Repository" to "مستودع خاص", "Initialize with README" to "إضافة README",
        "Delete Repository Permanently" to "حذف المستودع نهائياً", "Delete Forever" to "حذف نهائياً", "Activity & errors" to "النشاط والأخطاء",
        "Last commit" to "آخر commit", "Name (A → Z)" to "الاسم (أ → ي)", "Name (Z → A)" to "الاسم (ي → أ)", "Most stars" to "الأكثر نجوماً", "Most forks" to "الأكثر Forks",
        "Newest created" to "الأحدث إنشاءً", "Largest" to "الأكبر حجماً", "Most open issues" to "الأكثر مشاكل مفتوحة", "Offline — showing saved repositories. Pull to refresh when you are back online." to "غير متصل — تظهر المستودعات المحفوظة. اسحب للتحديث عند عودة الإنترنت.",
        // files tab
        "Add Files" to "إضافة ملفات", "Add Folder" to "إضافة مجلد", "Queue" to "القائمة", "Filter files in this folder" to "تصفية ملفات هذا المجلد", "Latest commit…" to "آخر commit…",
        "Sort: Name" to "الترتيب: الاسم", "Sort: Modified" to "الترتيب: آخر تعديل", "Sort: Size" to "الترتيب: الحجم", "Last modified" to "آخر تعديل", "Size" to "الحجم",
        "View / Edit" to "عرض / تعديل", "Move / Rename" to "نقل / إعادة تسمية", "Download as ZIP" to "تحميل كملف ZIP", "Search in this folder" to "بحث في هذا المجلد",
        "Stage delete" to "تجهيز الحذف", "Stage move" to "تجهيز النقل", "Stage upload" to "تجهيز الرفع", "Create New Branch" to "إنشاء فرع جديد", "+ New Branch" to "+ فرع جديد",
        "Delete a branch…" to "حذف فرع…", "Branch Name" to "اسم الفرع", "New file or folder" to "ملف أو مجلد جديد", "Create as Folder" to "إنشاء كمجلد",
        "Download repository (.zip)" to "تحميل المستودع (.zip)", "Command palette…" to "لوحة الأوامر…", "Editor settings & themes…" to "إعدادات المحرر والثيمات…",
        "Save this branch for offline use" to "حفظ هذا الفرع للعمل بدون إنترنت",
        // editor
        "Quick open" to "فتح سريع", "Quick open a file" to "فتح ملف بسرعة", "Open Explorer" to "فتح المستكشف", "New file" to "ملف جديد", "Command palette" to "لوحة الأوامر",
        "GitUploader Editor" to "محرر GitUploader", "EXPLORER" to "المستكشف", "Find file…" to "ابحث عن ملف…", "New file here" to "ملف جديد هنا", "New folder here" to "مجلد جديد هنا",
        "Upload files here" to "رفع ملفات هنا", "Upload folder here" to "رفع مجلد هنا", "Search in folder" to "بحث في المجلد", "Rename / Move" to "إعادة تسمية / نقل",
        "Go to line" to "اذهب إلى سطر", "Go to symbol" to "اذهب إلى رمز", "Unsaved changes" to "تغييرات غير محفوظة", "READ-ONLY" to "قراءة فقط", "Find (Enter = new line)" to "بحث (Enter = سطر جديد)",
        "Replace with" to "استبدال بـ", "Commit changes" to "حفظ التغييرات (Commit)", "Commit message" to "رسالة الـCommit", "Commit" to "Commit",
        "Download all logs (.zip)" to "تحميل كل السجلات (.zip)", "Blame" to "Blame", "Original" to "الأصل", "Keep yours" to "إبقاء نسختي", "Take base" to "أخذ نسخة الأساس", "Keep both" to "إبقاء الاثنين",
        // search
        "In files" to "داخل الملفات", "File names" to "أسماء الملفات", "Search text" to "نص البحث", "Aa  Match case" to "مطابقة الحروف", "Whole word" to "كلمة كاملة", ".*  Regex" to ".*  تعبير نمطي",
        "⏎  Multiline" to "⏎  متعدد الأسطر", "Filters" to "فلاتر", "Include" to "تضمين", "Exclude" to "استبعاد", "Replace with (empty = delete matches)" to "استبدال بـ (فارغ = حذف النتائج)",
        "Replace & commit" to "استبدال وتجهيز", "Indexing repository…" to "فهرسة المستودع…", "☑ TODO / FIXME" to "☑ TODO / FIXME",
        // changes
        "Create a new branch for this commit" to "إنشاء فرع جديد لهذا الـCommit", "New branch name" to "اسم الفرع الجديد", "Discard all" to "تجاهل الكل", "Discard all changes?" to "تجاهل كل التغييرات؟",
        "Changed on GitHub" to "تغيّر على GitHub", "Edited files" to "ملفات معدّلة",
        // github
        "Open a pull request" to "فتح طلب دمج", "Create as draft" to "إنشاء كمسودة", "Conversation" to "المحادثة", "Add to review" to "إضافة للمراجعة", "Comment now" to "تعليق الآن",
        "Submit review" to "إرسال المراجعة", "Resolve conflicts here" to "حل التعارضات هنا", "Complete merge" to "إكمال الدمج", "Confirm merge" to "تأكيد الدمج", "Close issue" to "إغلاق المشكلة", "Reopen issue" to "إعادة فتح المشكلة",
        "Reopen pull request" to "إعادة فتح طلب الدمج", "New issue" to "مشكلة جديدة", "New release" to "إصدار جديد", "New milestone" to "Milestone جديد", "New label" to "وسم جديد", "New gist" to "Gist جديد",
        "Revert this commit" to "عكس هذا الـCommit", "Cherry-pick here" to "Cherry-pick هنا", "Restore this version" to "استرجاع هذه النسخة", "Restore previous version" to "استرجاع النسخة السابقة",
        "Repository settings" to "إعدادات المستودع", "Collaborators" to "المتعاونون", "Labels" to "الوسوم", "Milestones" to "Milestones", "Security alerts (Dependabot)" to "تنبيهات الأمان",
        "Branch protection" to "حماية الفرع", "Actions secrets" to "أسرار Actions", "Open" to "فتح", "Closed" to "مغلق",
        // actions
        "Run workflow" to "تشغيل workflow", "Re-run all jobs" to "إعادة تشغيل كل المهام", "Re-run failed jobs" to "إعادة تشغيل المهام الفاشلة", "Cancel run" to "إلغاء التشغيل", "Delete run" to "حذف التشغيل",
        "Full log" to "السجل الكامل", "Logs" to "السجلات", "Failed" to "فشل", "Success" to "نجح", "Running" to "قيد التشغيل", "Queued" to "في الانتظار", "Cancelled" to "ملغى",
        // settings
        "Account" to "الحساب", "Appearance" to "المظهر", "App theme" to "سمة التطبيق", "System" to "النظام", "Light" to "فاتح", "Dark" to "داكن", "Language" to "اللغة",
        "Editor theme, font, indentation…" to "ثيم المحرر والخط والمسافات…", "Notifications & security" to "الإشعارات والأمان", "Background notifications" to "إشعارات في الخلفية", "Lock the app" to "قفل التطبيق",
        "App updates" to "تحديثات التطبيق", "Check for updates" to "التحقق من التحديثات", "About this build" to "عن هذه النسخة", "Sign out?" to "تسجيل الخروج؟", "Editor settings" to "إعدادات المحرر",
        "Color theme" to "ثيم الألوان", "Tab size" to "حجم المسافة البادئة", "Word wrap" to "التفاف الأسطر", "Line numbers" to "أرقام الأسطر",
        // login / auth
        "Retry with saved sign-in" to "إعادة المحاولة بالدخول المحفوظ", "Authorize with GitHub" to "التصريح عبر GitHub", "GitHub Personal Access Token" to "رمز GitHub الشخصي (Token)",
        // misc dialogs
        "Initial Content (optional)" to "المحتوى الأولي (اختياري)", "Delete a branch" to "حذف فرع", "Diff not available." to "المقارنة غير متاحة.", "Identical." to "متطابق.",
        "This repository has no README." to "لا يوجد README لهذا المستودع.", "Loading workflows…" to "جارٍ تحميل workflows…", "No steps reported yet." to "لا توجد خطوات بعد.",
        "Reading logs…" to "جارٍ قراءة السجلات…", "Unread" to "غير مقروء", "Details ›" to "التفاصيل ›", "Parent" to "الأصل", "Draft" to "مسودة", "Description (optional)" to "الوصف (اختياري)",
        "Quick actions" to "إجراءات سريعة", "Filter…" to "تصفية…", "Filter issues…" to "تصفية المشاكل…", "Filter lines containing…" to "تصفية الأسطر التي تحتوي…"
    )

    private val rules: List<Pair<Regex, (MatchResult) -> String>> = listOf(
        Regex("^(\\d+) repositories$") to { m -> "${m.groupValues[1]} مستودع" },
        Regex("^(\\d+) selected$") to { m -> "${m.groupValues[1]} محدد" },
        Regex("^Commit (\\d+) change\\(s\\)$") to { m -> "حفظ ${m.groupValues[1]} تغيير (Commit)" },
        Regex("^Sort: (.+)$") to { m -> "الترتيب: " + translate(m.groupValues[1]) },
        Regex("^Commit to (.+)$") to { m -> "Commit إلى " + translate(m.groupValues[1]) },
        Regex("^(\\d+) lines$") to { m -> "${m.groupValues[1]} سطر" },
        Regex("^Ln (\\d+), Col (\\d+)(.*)$") to { m -> "س ${m.groupValues[1]}، ع ${m.groupValues[2]}${m.groupValues[3]}" },
        Regex("^Edited files \\((\\d+)\\)$") to { m -> "ملفات معدّلة (${m.groupValues[1]})" },
        Regex("^File operations \\((\\d+)\\)$") to { m -> "عمليات الملفات (${m.groupValues[1]})" },
        Regex("^Files \\((\\d+)\\)$") to { m -> "الملفات (${m.groupValues[1]})" },
        Regex("^Commits \\((\\d+)\\)$") to { m -> "الـCommits (${m.groupValues[1]})" },
        Regex("^Jobs \\((\\d+)\\)$") to { m -> "المهام (${m.groupValues[1]})" },
        Regex("^Artifacts \\((\\d+)\\)$") to { m -> "الملفات الناتجة (${m.groupValues[1]})" }
    )

    fun translate(text: String): String {
        ar[text]?.let { return it }
        for ((re, f) in rules) re.matchEntire(text)?.let { return f(it) }
        return text
    }
}

/** Drop-in replacement for material3 Text: translates literal UI strings when the app language is Arabic. */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalTextStyle.current
) {
    val shown = if (LocalLang.current == "ar") Tr.translate(text) else text
    androidx.compose.material3.Text(
        shown, modifier, color, fontSize, fontStyle, fontWeight, fontFamily, letterSpacing, textDecoration,
        textAlign, lineHeight, overflow, softWrap, maxLines, minLines, onTextLayout, style
    )
}

@Composable
fun Text(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current
) {
    androidx.compose.material3.Text(
        text, modifier, color, fontSize, fontStyle, fontWeight, fontFamily, letterSpacing, textDecoration,
        textAlign, lineHeight, overflow, softWrap, maxLines, minLines, emptyMap(), onTextLayout, style
    )
}

/** Code and diffs are always left-to-right, even in the Arabic (RTL) layout. */
@Composable
fun Ltr(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)
}
