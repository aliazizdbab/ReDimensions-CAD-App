package com.redimensions.cad.util

import com.redimensions.cad.model.AppLanguage
import com.redimensions.cad.model.MeasurementTool
import com.redimensions.cad.model.SnapMode

class AppStrings(val lang: AppLanguage) {
    private fun t(ar: String, en: String) = if (lang == AppLanguage.ARABIC) ar else en

    val appTitle get() = t("ReDimensions — قياس المخططات", "ReDimensions CAD")
    val projects get() = t("المشاريع", "Projects")
    val importBlueprint get() = t("استيراد مخطط", "Import Blueprint")
    val restoreBackup get() = t("استعادة نسخة", "Restore Backup")
    val noProjectsTitle get() = t("لا توجد مشاريع بعد", "No Projects Yet")
    val noProjectsSubtitle get() = t(
        "استورد مخطط PDF أو DXF أو SVG أو صورة (PNG/JPG) للبدء بالمعايرة والقياس بدقة CAD.",
        "Import a PDF, DXF, SVG, or image blueprint to calibrate scale and take CAD-grade measurements."
    )
    val supportedFormatsHint get() = t(
        "يدعم: PDF (متجه/مسح)، DXF، SVG، PNG/JPG/WebP، مع فحص DWG/SKP",
        "Supports: PDF (Vector/Scan), DXF, SVG, PNG/JPG/WebP, plus DWG/SKP guide"
    )
    val settings get() = t("الإعدادات", "Settings")
    val delete get() = t("حذف", "Delete")
    val cancel get() = t("إلغاء", "Cancel")
    val save get() = t("حفظ", "Save")
    val apply get() = t("تطبيق", "Apply")
    val close get() = t("إغلاق", "Close")
    val done get() = t("إنهاء", "Done")
    val clearAll get() = t("مسح الكل", "Clear All")
    val back get() = t("رجوع", "Back")

    // Workspace HUD & Calibration
    val notCalibrated get() = t("غير معاير", "Uncalibrated")
    val calibrate get() = t("معايرة", "Calibrate")
    val calibrationTitle get() = t("معايرة المقياس (نقطتان)", "Scale Calibration (2-Point)")
    val profileName get() = t("اسم المقياس / المنظور", "Viewport / Profile Name")
    val realDistance get() = t("القيمة الحقيقية", "Real-World Value")
    val unitLabel get() = t("الوحدة", "Unit")
    val axisSkewCheck get() = t("معايرة منفصلة لمحور X و Y (للمخططات الممسوحة المائلة)", "Independent X/Y Axis Skew Calibration")
    val yScaleFactor get() = t("نسبة تصحيح محور Y (مثال 1.00)", "Y-Axis Correction Ratio (e.g. 1.00)")
    val calibrationProfiles get() = t("مقاييس متعددة", "Scale Profiles")
    val addNewProfile get() = t("إضافة مقياس جديد", "Add New Scale Profile")
    val calibrateHint get() = t("اختر نقطتين على بُعد معروف في المخطط", "Tap two points on a known reference dimension")
    val chainHint get() = t("انقر النقاط المتتالية ثم اضغط (إنهاء)", "Tap consecutive points, then tap Done")
    val polygonHint get() = t("انقر رؤوس المضلع ثم اضغط (إنهاء)", "Tap polygon vertices, then tap Done")
    val circle3PtHint get() = t("اختر 3 نقاط على محيط الدائرة أو القوس", "Pick 3 points along the circle or arc")
    val angle3PtHint get() = t("اختر النقطة الأولى، ثم رأس الزاوية، ثم النقطة الثانية", "Pick point 1, vertex, then point 2")
    val angle2LineHint get() = t("اختر نقطتي الخط الأول ثم نقطتي الخط الثاني", "Pick 2 points for Line 1, then 2 points for Line 2")
    val vectorCircleHint get() = t("انقر على دائرة أو قوس متجه للقياس المباشر", "Tap a vector circle or arc to measure R & Ø")

    // Layers & Rotate
    val layers get() = t("الطبقات", "Layers")
    val noLayers get() = t("لا توجد طبقات متجهة في هذا الملف", "No vector layers in this document")
    val rotate90 get() = t("تدوير 90°", "Rotate 90°")
    val resetView get() = t("ملاءمة الشاشة", "Fit View")
    val undo get() = t("تراجع", "Undo")
    val redo get() = t("إعادة", "Redo")
    val snapSettings get() = t("التقاط OSNAP", "OSNAP")
    val ortho get() = t("تعامد 90°", "Ortho")
    val polar get() = t("قطبي 45°", "Polar 45°")
    val loupe get() = t("العدسة", "Loupe")

    // Edit Measurement
    val editMeasurement get() = t("تعديل القياس", "Edit Measurement")
    val customLabel get() = t("التسمية / الملاحظة (مثال: عرض القاعدة)", "Label / Note (e.g. Base Width)")
    val colorLabel get() = t("اللون", "Color")
    val lockMeasurement get() = t("قفل القياس (منع التعديل)", "Lock Measurement")

    // Export
    val exportTitle get() = t("تصدير ومشاركة", "Export & Share")
    val exportPng get() = t("صورة مخطط عالية الدقة (PNG)", "Annotated Blueprint (High-Res PNG)")
    val exportPdf get() = t("ملف PDF مع الأبعاد", "Annotated Blueprint (PDF)")
    val exportCsv get() = t("جدول القياسات (CSV)", "Measurements Table (CSV)")
    val exportDxf get() = t("ملف هندسي CAD بمقياس حقيقي (DXF)", "Traced Scaled Geometry (DXF)")
    val exportBackup get() = t("نسخة احتياطية للمشروع (.redim.json)", "Project Backup (.redim.json)")

    // Settings
    val languageLabel get() = t("اللغة (تبديل فوري)", "Language (Instant Switch)")
    val themeLabel get() = t("الوضع الداكن (CAD Dark)", "Dark Mode (CAD Dark)")
    val displayUnitLabel get() = t("وحدة العرض الحالية", "Display Unit")
    val decimalPrecision get() = t("دقة الكسور العشرية", "Decimal Precision")
    val imperialFormatLabel get() = t("تنسيق الوحدات الإمبراطورية", "Imperial Format")
    val snapRadiusLabel get() = t("نصف قطر الالتقاط (Snap Radius)", "Snap Radius")
    val annotationScaleLabel get() = t("حجم نصوص وخطوط القياسات", "Dimension Text & Line Size")
    val measurementsList get() = t("قائمة القياسات", "Measurements List")
    val noMeasurementsYet get() = t("لا توجد قياسات في هذه الصفحة بعد", "No measurements on this page yet")
    val loupeEnableLabel get() = t("العدسة المكبّرة العائمة عند اللمس", "Floating Precision Loupe")

    // Auto-Updater (GitHub Releases)
    val updatesSection get() = t("التحديثات التلقائية (GitHub)", "Auto-Updates (GitHub)")
    val currentVersion get() = t("الإصدار الحالي", "Current Version")
    val checkUpdates get() = t("فحص التحديثات الآن", "Check for Updates")
    val checkingUpdates get() = t("جاري البحث عن تحديثات...", "Checking for updates...")
    val upToDate get() = t("التطبيق محدّث لآخر إصدار", "You're on the latest version")
    val updateAvailableTitle get() = t("تحديث جديد متاح!", "Update Available!")
    val updateNow get() = t("تحديث الآن", "Update Now")
    val later get() = t("لاحقاً", "Later")
    val downloadingUpdate get() = t("جاري تحميل التحديث...", "Downloading update...")
    val installPermissionHint get() = t(
        "يرجى السماح بتثبيت التطبيقات من هذا المصدر ثم الضغط على (تحديث الآن) مجدداً.",
        "Please allow installing updates from this source, then tap Update Now again."
    )

    fun toolName(tool: MeasurementTool): String = when (tool) {
        MeasurementTool.SELECT -> t("تحديد وتعديل", "Select / Edit")
        MeasurementTool.CALIBRATE_2PT -> t("معايرة نقطتين", "2-Pt Calibrate")
        MeasurementTool.LINEAR_ALIGNED -> t("طول مائل", "Aligned")
        MeasurementTool.LINEAR_HORIZONTAL -> t("أفقي ΔX", "Horiz ΔX")
        MeasurementTool.LINEAR_VERTICAL -> t("عمودي ΔY", "Vert ΔY")
        MeasurementTool.LINEAR_CHAIN -> t("متسلسل", "Chain")
        MeasurementTool.ANGLE_3PT -> t("زاوية 3 نقاط", "3-Pt Angle")
        MeasurementTool.ANGLE_2LINE -> t("زاوية خطين", "2-Line Angle")
        MeasurementTool.CIRCLE_VECTOR -> t("دائرة متجهة", "Vector Circle")
        MeasurementTool.CIRCLE_3PT -> t("دائرة 3 نقاط", "3-Pt Circle")
        MeasurementTool.AREA_POLYGON -> t("مساحة مضلع", "Polygon Area")
        MeasurementTool.AREA_RECTANGLE -> t("مساحة مستطيل", "Rect Area")
        MeasurementTool.AREA_CIRCLE -> t("مساحة دائرة", "Circle Area")
        MeasurementTool.ERASER -> t("ممحاة", "Eraser")
    }

    fun snapName(mode: SnapMode): String = when (mode) {
        SnapMode.ENDPOINT -> t("نقطة نهاية (مربع)", "Endpoint (Square)")
        SnapMode.MIDPOINT -> t("منتصف (مثلث)", "Midpoint (Triangle)")
        SnapMode.CENTER -> t("مركز دائرة (دائرة+)", "Center (Circle+)")
        SnapMode.QUADRANT -> t("ربع دائرة (معين)", "Quadrant (Diamond)")
        SnapMode.INTERSECTION -> t("تقاطع (X)", "Intersection (X)")
        SnapMode.PERPENDICULAR -> t("عمودي", "Perpendicular")
        SnapMode.NEAREST -> t("أقرب نقطة", "Nearest")
        SnapMode.RASTER_SMART -> t("التقاط ذكي للصور", "Smart Raster Snap")
    }
}
