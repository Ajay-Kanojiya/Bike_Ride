package com.bikeride.core.maps

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCAction
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVAuthorizationStatusNotDetermined
import platform.AVFoundation.AVCaptureConnection
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureMetadataOutput
import platform.AVFoundation.AVCaptureMetadataOutputObjectsDelegateProtocol
import platform.AVFoundation.AVCaptureOutput
import platform.AVFoundation.AVCaptureSession
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVMetadataMachineReadableCodeObject
import platform.AVFoundation.AVMetadataObjectTypeQRCode
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType
import platform.Foundation.NSSelectorFromString
import platform.UIKit.UIApplication
import platform.UIKit.UIButton
import platform.UIKit.UIButtonTypeSystem
import platform.UIKit.UIColor
import platform.UIKit.UIControlEventTouchUpInside
import platform.UIKit.UIControlStateNormal
import platform.UIKit.UIModalPresentationFullScreen
import platform.UIKit.UIViewController
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue

/** Requires `NSCameraUsageDescription` in the iOS app's Info.plist. */
@Composable
actual fun rememberQrScanLauncher(onResult: (QrScanResult) -> Unit): () -> Unit {
    val latest = rememberUpdatedState(onResult)
    return remember {
        {
            val deliver: (QrScanResult) -> Unit = { latest.value(it) }
            when (AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)) {
                AVAuthorizationStatusAuthorized -> presentScanner(deliver)
                AVAuthorizationStatusNotDetermined -> AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { granted ->
                    dispatch_async(dispatch_get_main_queue()) {
                        if (granted) presentScanner(deliver) else deliver(QrScanResult.Failed("Camera access is needed to scan QR codes."))
                    }
                }
                else -> deliver(QrScanResult.Failed("Allow camera access for BikeRide in Settings to scan QR codes."))
            }
        }
    }
}

private fun presentScanner(onResult: (QrScanResult) -> Unit) {
    var top: UIViewController? = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (top?.presentedViewController != null) top = top.presentedViewController
    val host = top ?: return onResult(QrScanResult.Failed("Unable to open the camera."))
    val scanner = QrScannerViewController(onResult)
    scanner.modalPresentationStyle = UIModalPresentationFullScreen
    host.presentViewController(scanner, animated = true, completion = null)
}

@OptIn(ExperimentalForeignApi::class)
private class QrScannerViewController(
    private val onResult: (QrScanResult) -> Unit,
) : UIViewController(nibName = null, bundle = null), AVCaptureMetadataOutputObjectsDelegateProtocol {

    private val session = AVCaptureSession()
    private var previewLayer: AVCaptureVideoPreviewLayer? = null
    private var finished = false

    override fun viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = UIColor.blackColor
        val device = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo)
        val input = device?.let { AVCaptureDeviceInput.deviceInputWithDevice(it, error = null) }
        if (input == null || !session.canAddInput(input)) {
            finish(QrScanResult.Failed("Camera is unavailable."))
            return
        }
        session.addInput(input)
        val output = AVCaptureMetadataOutput()
        if (!session.canAddOutput(output)) {
            finish(QrScanResult.Failed("QR scanning is unavailable."))
            return
        }
        session.addOutput(output)
        output.setMetadataObjectsDelegate(this, queue = dispatch_get_main_queue())
        output.metadataObjectTypes = listOf(AVMetadataObjectTypeQRCode)

        previewLayer = AVCaptureVideoPreviewLayer(session = session).also { layer ->
            layer.videoGravity = AVLayerVideoGravityResizeAspectFill
            view.layer.addSublayer(layer)
        }

        val cancel = UIButton.buttonWithType(UIButtonTypeSystem)
        cancel.setTitle("Cancel", forState = UIControlStateNormal)
        cancel.setTitleColor(UIColor.whiteColor, forState = UIControlStateNormal)
        cancel.addTarget(this, NSSelectorFromString("onCancel"), UIControlEventTouchUpInside)
        cancel.setFrame(platform.CoreGraphics.CGRectMake(16.0, 56.0, 96.0, 44.0))
        view.addSubview(cancel)
    }

    override fun viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        previewLayer?.setFrame(view.layer.bounds)
    }

    override fun viewDidAppear(animated: Boolean) {
        super.viewDidAppear(animated)
        // startRunning blocks, so keep it off the main thread.
        dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) { session.startRunning() }
    }

    override fun captureOutput(
        output: AVCaptureOutput,
        didOutputMetadataObjects: List<*>,
        fromConnection: AVCaptureConnection,
    ) {
        val text = didOutputMetadataObjects.firstNotNullOfOrNull { (it as? AVMetadataMachineReadableCodeObject)?.stringValue }
        if (!text.isNullOrBlank()) finish(QrScanResult.Scanned(text))
    }

    @ObjCAction
    fun onCancel() = finish(QrScanResult.Cancelled)

    private fun finish(result: QrScanResult) {
        if (finished) return
        finished = true
        if (session.running) session.stopRunning()
        val presenter = presentingViewController
        if (presenter != null) {
            dismissViewControllerAnimated(true) { onResult(result) }
        } else {
            onResult(result)
        }
    }
}
