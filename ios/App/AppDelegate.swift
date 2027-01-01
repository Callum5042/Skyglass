import UIKit
import WebKit
import CoreLocation
import CoreMotion
import AVFoundation
import CoreMedia

@main
final class AppDelegate: UIResponder, UIApplicationDelegate {
    var window: UIWindow?
    func application(_ application: UIApplication, didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        let window = UIWindow(frame: UIScreen.main.bounds)
        window.rootViewController = SkyController()
        window.makeKeyAndVisible()
        self.window = window
        return true
    }
}

final class SkyController: UIViewController, WKNavigationDelegate, WKScriptMessageHandler, CLLocationManagerDelegate {
    private var web: WKWebView!
    private let location = CLLocationManager(), motion = CMMotionManager()
    private let session = AVCaptureSession()
    private let captureQueue = DispatchQueue(label: "Skyglass.camera")
    private var layer: AVCaptureVideoPreviewLayer!
    private var cameraWanted = false, pointingWanted = false, ready = false
    private var cameraFOV: Double = 60
    private var lastLocation: CLLocation?
    private var cameraGeneration = 0
    private let demo = ProcessInfo.processInfo.arguments.contains("-skyglass-demo")
    override var preferredStatusBarStyle: UIStatusBarStyle { .lightContent }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = UIColor(red: 0.025, green: 0.06, blue: 0.11, alpha: 1)
        layer = AVCaptureVideoPreviewLayer(session: session)
        layer.videoGravity = .resizeAspectFill
        view.layer.addSublayer(layer)
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .nonPersistent()
        config.userContentController.add(self, name: "sky")
        if demo { config.userContentController.addUserScript(WKUserScript(source: "window.SKY_DEMO=true", injectionTime: .atDocumentStart, forMainFrameOnly: true)) }
        web = WKWebView(frame: .zero, configuration: config)
        web.isOpaque = false
        web.backgroundColor = .clear
        web.scrollView.backgroundColor = .clear
        web.scrollView.contentInsetAdjustmentBehavior = .never
        web.scrollView.bounces = false
        web.navigationDelegate = self
        view.addSubview(web)
        location.delegate = self
        location.desiredAccuracy = kCLLocationAccuracyKilometer
        NotificationCenter.default.addObserver(self, selector: #selector(suspendHardware), name: UIApplication.willResignActiveNotification, object: nil)
        NotificationCenter.default.addObserver(self, selector: #selector(resumeHardware), name: UIApplication.didBecomeActiveNotification, object: nil)
        guard let file = Bundle.main.url(forResource: "index", withExtension: "html", subdirectory: "Sky") else {
            let error = UILabel(frame: view.bounds); error.text = "The offline sky catalogue is missing."; error.textColor = .white; view.addSubview(error); return
        }
        web.loadFileURL(file, allowingReadAccessTo: file.deletingLastPathComponent())
    }
    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        layer.frame = view.bounds; web.frame = view.bounds
        if layer.connection?.isVideoOrientationSupported == true { layer.connection?.videoOrientation = .portrait }
    }
    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        guard let url = action.request.url, url.isFileURL,
              let root = Bundle.main.resourceURL?.appendingPathComponent("Sky").standardizedFileURL.path,
              url.standardizedFileURL.path == root + "/index.html" else { decisionHandler(.cancel); return }
        decisionHandler(.allow)
    }
    private func send(_ item: [String:Any]) {
        guard ready, let data = try? JSONSerialization.data(withJSONObject: item), let json = String(data: data, encoding: .utf8) else { return }
        web.evaluateJavaScript("window.skyNative(" + json + ")",completionHandler: nil)
    }
    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
        guard message.frameInfo.isMainFrame, let command = message.body as? String else { return }
        switch command {
        case "ready": ready = true
        case "location":
            guard !demo else { send(["type":"notice","text":"The preview uses Greenwich."]); return }
            switch location.authorizationStatus {
            case .notDetermined: location.requestWhenInUseAuthorization()
            case .authorizedWhenInUse, .authorizedAlways: location.requestLocation()
            default: send(["type":"notice","text":"Location is off. Enter coordinates in Display or allow location in Settings."])
            }
        case "pointOn": pointingWanted = true; startMotion()
        case "pointOff": pointingWanted = false; motion.stopDeviceMotionUpdates(); send(["type":"motionOff"])
        case "cameraOn": cameraWanted = true; requestCamera()
        case "cameraOff": cameraWanted = false; stopCamera()
        default: break
        }
    }
    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        if !demo && (manager.authorizationStatus == .authorizedWhenInUse || manager.authorizationStatus == .authorizedAlways) { manager.requestLocation() }
    }
    func locationManager(_ manager: CLLocationManager, didUpdateLocations positions: [CLLocation]) {
        guard let p = positions.last, p.horizontalAccuracy >= 0 else { return }
        lastLocation = p
        send(["type":"location","lat":p.coordinate.latitude,"lon":p.coordinate.longitude])
        if pointingWanted { startMotion() }
    }
    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        send(["type":"notice","text":"No location fix. Enter your coordinates in Display."])
    }
    private func startMotion() {
        let trueNorth = CMMotionManager.availableAttitudeReferenceFrames().contains(.xTrueNorthZVertical)
        guard !demo, motion.isDeviceMotionAvailable, trueNorth, lastLocation != nil else {
            motion.stopDeviceMotionUpdates(); pointingWanted = false
            send(["type":"motionOff","text":"Pointing needs location, motion and true north. Use your location first, or drag the chart."]); return
        }
        motion.stopDeviceMotionUpdates()
        motion.deviceMotionUpdateInterval = 1.0 / 25
        motion.startDeviceMotionUpdates(using: .xTrueNorthZVertical, to: .main) { [weak self] value, error in
            guard let self, self.pointingWanted else { return }
            guard error == nil, let m = value?.attitude.rotationMatrix else {
                self.pointingWanted = false; self.motion.stopDeviceMotionUpdates()
                self.send(["type":"motionOff","text":"Motion unavailable. Drag the chart instead."]); return
            }
            // Reference axes: north, west, up. In portrait the rear lens points down device -Z.
            self.send(["type":"attitude","right":[m.m11,m.m12,m.m13],"up":[m.m21,m.m22,m.m23],"front":[-m.m31,-m.m32,-m.m33]])
        }
    }
    private func requestCamera() {
        guard !demo else { cameraWanted = false; send(["type":"cameraOff","text":"Camera is unavailable in preview."]); return }
        switch AVCaptureDevice.authorizationStatus(for:.video) {
        case .authorized: startCamera()
        case .notDetermined:
            AVCaptureDevice.requestAccess(for:.video) { [weak self] granted in
                DispatchQueue.main.async {
                    guard let self, self.cameraWanted else { return }
                    if granted { self.startCamera() } else { self.cameraDenied() }
                }
            }
        default: cameraDenied()
        }
    }
    private func cameraDenied() {
        cameraWanted = false; send(["type":"cameraOff","text":"Camera is off. You can still explore the chart."])
    }
    private func startCamera() {
        guard UIApplication.shared.applicationState == .active else { return }
        cameraGeneration += 1; let generation = cameraGeneration
        let session = self.session
        captureQueue.async {
            guard let device = AVCaptureDevice.default(.builtInWideAngleCamera, for:.video, position:.back) else {
                DispatchQueue.main.async { if generation == self.cameraGeneration { self.cameraDenied() } }; return
            }
            if session.inputs.isEmpty {
                guard let input = try? AVCaptureDeviceInput(device:device), session.canAddInput(input) else {
                    DispatchQueue.main.async { if generation == self.cameraGeneration { self.cameraDenied() } }; return
                }
                session.beginConfiguration()
                if session.canSetSessionPreset(.hd1280x720) { session.sessionPreset = .hd1280x720 }
                session.addInput(input); session.commitConfiguration()
            }
            if !session.isRunning { session.startRunning() }
            let running = session.isRunning
            let raw = Double(device.activeFormat.videoFieldOfView)
            let dims = CMVideoFormatDescriptionGetDimensions(device.activeFormat.formatDescription)
            DispatchQueue.main.async {
                guard generation == self.cameraGeneration else { return }
                guard running else { self.cameraDenied(); return }
                let aspect = max(1,Double(dims.width)/Double(max(1,dims.height)))
                let screen = Double(self.view.bounds.height/max(1,self.view.bounds.width))
                self.cameraFOV = 360 / .pi * atan(tan(raw * .pi / 360) * min(1,screen/aspect))
                self.view.setNeedsLayout()
                self.send(["type":"cameraOn","fov":self.cameraFOV])
            }
        }
    }
    private func stopCamera() {
        cameraGeneration += 1
        let s = session
        captureQueue.async { if s.isRunning { s.stopRunning() } }
        send(["type":"cameraOff"])
    }
    @objc private func suspendHardware() { motion.stopDeviceMotionUpdates(); stopCamera() }
    @objc private func resumeHardware() {
        if pointingWanted { startMotion() }
        if cameraWanted { requestCamera() }
    }
}
