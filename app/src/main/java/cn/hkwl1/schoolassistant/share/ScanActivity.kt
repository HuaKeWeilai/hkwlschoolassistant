package cn.hkwl1.schoolassistant.share

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.Executors

/**
 * 扫码页：CameraX 取景 + ZXing 解二维码。
 * 只认课表分享码（形如 https://school.hkwl1.cn/xxxxxxxx 或裸 8 位编号），
 * 扫码完成后把编号放进 Intent 结果返回。
 */
class ScanActivity : AppCompatActivity(), ImageAnalysis.Analyzer {

    companion object {
        const val EXTRA_CODE = "scan_code"
        private const val REQ_CAMERA = 300
    }

    private lateinit var previewView: PreviewView
    private val executor = Executors.newSingleThreadExecutor()

    @Volatile
    private var handled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()

        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (granted) startCamera() else requestPermissions(arrayOf(Manifest.permission.CAMERA), REQ_CAMERA)
    }

    private fun buildUi() {
        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)

        previewView = PreviewView(this)
        root.addView(
            previewView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        root.addView(
            Overlay(this),
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        val tip = TextView(this).apply {
            text = "对准课表二维码"
            setTextColor(Color.WHITE)
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(0, dp(48), 0, 0)
        }
        root.addView(
            tip,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            )
        )

        val hint = TextView(this).apply {
            text = "扫到后会自动返回上一页"
            setTextColor(Color.argb(170, 255, 255, 255))
            textSize = 12f
            gravity = Gravity.CENTER
        }
        root.addView(
            hint,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            ).apply { bottomMargin = dp(110) }
        )

        val cancel = TextView(this).apply {
            text = "取消"
            setTextColor(Color.WHITE)
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(16))
            setOnClickListener { finish() }
        }
        root.addView(
            cancel,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            ).apply { bottomMargin = dp(40) }
        )

        setContentView(root)
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also { it.setAnalyzer(executor, this) }

            runCatching {
                provider.unbindAll()
                provider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis
                )
            }.onFailure {
                Toast.makeText(this, "相机启动失败：${it.message}", Toast.LENGTH_LONG).show()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    override fun analyze(image: ImageProxy) {
        if (handled) {
            image.close()
            return
        }
        try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val data = ByteArray(buffer.remaining())
            buffer.get(data)

            val rowStride = plane.rowStride
            val w = image.width
            val h = image.height

            if (data.size >= rowStride * h && w > 0 && h > 0) {
                val source = PlanarYUVLuminanceSource(data, rowStride, h, 0, 0, w, h, false)
                val bitmap = BinaryBitmap(HybridBinarizer(source))

                val r = MultiFormatReader().apply {
                    setHints(
                        mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE))
                    )
                }
                val result = runCatching { r.decodeWithState(bitmap) }.getOrNull()
                if (result != null) {
                    val code = ShareApi.normalize(result.text)
                    if (code != null) {
                        handled = true
                        runOnUiThread { finishWith(code) }
                    }
                }
            }
        } catch (_: Throwable) {
            // 单帧失败不处理，继续下一帧
        } finally {
            image.close()
        }
    }

    private fun finishWith(code: String) {
        setResult(RESULT_OK, Intent().putExtra(EXTRA_CODE, code))
        finish()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_CAMERA) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                startCamera()
            } else {
                Toast.makeText(this, "没有相机权限，无法扫码", Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdownNow()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    /** 取景遮罩：中间挖正方形，画一圈蓝色边框 */
    private class Overlay(context: Context) : View(context) {

        private val mask = Paint().apply { color = Color.argb(150, 0, 0, 0) }
        private val frame = Paint().apply {
            color = Color.parseColor("#3BA5F5")
            style = Paint.Style.STROKE
            strokeWidth = 5f
            isAntiAlias = true
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            val s = minOf(w, h) * 0.66f
            val l = (w - s) / 2f
            val t = (h - s) / 2f

            canvas.drawRect(0f, 0f, w, t, mask)
            canvas.drawRect(0f, t + s, w, h, mask)
            canvas.drawRect(0f, t, l, t + s, mask)
            canvas.drawRect(l + s, t, w, t + s, mask)

            canvas.drawRoundRect(l, t, l + s, t + s, 26f, 26f, frame)
        }
    }
}
