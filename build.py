"""Build a signed APK from local SDK archives. No dependency downloads."""
from pathlib import Path
import argparse
import hashlib
import os
import secrets
import subprocess
import tempfile
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parent
WORK = Path(os.environ.get("HOLST_WORK", Path.home() / ".pm-tools-holst"))
SDK = Path(os.environ.get("HOLST_SDK") or os.environ.get("ANDROID_HOME")
           or Path.home() / "AppData/Local/Android/Sdk")
TOOLS = SDK / "build-tools/36.0.0"
ANDROID = SDK / "platforms/android-36/android.jar"
if not TOOLS.exists():
    TOOLS = SDK / "android-16"
if not ANDROID.exists():
    ANDROID = SDK / "android-36/android.jar"
JDK = Path(os.environ.get("HOLST_JDK") or os.environ.get("JAVA_HOME") or ".")
BIN = JDK / "bin"
JAVA = BIN / "java.exe"
JAVAC = BIN / "javac.exe"
SIGNER = [JAVA, "-jar", TOOLS / "lib/apksigner.jar"]
AAPT = TOOLS / "aapt2.exe"
ALIGN = TOOLS / "zipalign.exe"
MANIFEST = ROOT / "AndroidManifest.xml"
TAG = "{http://schemas.android.com/apk/res/android}"


def run(*args, env=None):
    subprocess.run([str(x) for x in args], check=True, env=env, cwd=ROOT)


def signing_environment(create):
    # Keep the PKCS12 outside the source tree. Protect its password with Windows DPAPI.
    folder = WORK / "signing"
    key = folder / "holst.p12"
    protected = folder / "password.dpapi"
    dpapi = ["powershell.exe", "-NoProfile", "-NonInteractive", "-Command"]
    prefix = ("$ErrorActionPreference='Stop'; "
              "[void][Reflection.Assembly]::LoadWithPartialName('System.Security'); "
              "$scope=[Security.Cryptography.DataProtectionScope]::CurrentUser; ")
    if create:
        folder.mkdir(exist_ok=True)
        if any(folder.iterdir()):
            raise SystemExit("Signing folder is not empty. Refusing to replace an identity.")
        password = secrets.token_urlsafe(34)
        env = dict(os.environ, HOLST_STORE=password)
        cipher = subprocess.check_output([*dpapi, prefix +
            "$data=[Text.Encoding]::ASCII.GetBytes($env:HOLST_STORE); "
            "[Convert]::ToBase64String([Security.Cryptography.ProtectedData]::Protect("
            "$data,$null,$scope))"], env=env)
        with protected.open("xb") as f:
            f.write(cipher.strip())
        run(BIN / "keytool.exe", "-genkeypair", "-alias", "holst", "-keyalg", "RSA",
            "-keysize", 3072, "-validity", 10950, "-dname", "CN=Holst Tablet Local",
            "-keystore", key, "-storetype", "PKCS12", "-storepass:env", "HOLST_STORE",
            "-noprompt", env=env)
    if not key.is_file() or not protected.is_file():
        raise SystemExit("Local signing identity missing. Use --init-key only on the first build.")
    password = subprocess.check_output([*dpapi, prefix +
        "$data=[Convert]::FromBase64String([IO.File]::ReadAllText($env:HOLST_DPAPI)); "
        "[Text.Encoding]::ASCII.GetString([Security.Cryptography.ProtectedData]::Unprotect("
        "$data,$null,$scope))"],
        env=dict(os.environ, HOLST_DPAPI=str(protected))).decode("ascii").strip()
    return key, dict(os.environ, HOLST_STORE=password)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--init-key", action="store_true", help="First build only")
    parser.add_argument("--check", action="store_true", help="Test and compile without signing")
    opts = parser.parse_args()
    if not all(p.is_file() for p in (ANDROID, AAPT, ALIGN, JAVA, JAVAC)):
        raise SystemExit("Set JAVA_HOME and ANDROID_HOME to a JDK and Android SDK 36 with Build Tools 36.0.0.")
    manifest = ET.parse(MANIFEST).getroot()
    version = manifest.attrib[TAG + "versionName"]
    minimum = manifest.find("uses-sdk").attrib[TAG + "minSdkVersion"]
    output = ROOT / "dist" / f"PM-Tools-Holst-{version}.apk"
    if not opts.check and output.exists():
        raise SystemExit("APK already exists. Increment versionName and versionCode for a new build.")
    WORK.mkdir(exist_ok=True, parents=True)
    with tempfile.TemporaryDirectory(dir=WORK, prefix="apk-") as workdir:
        d = Path(workdir)
        run(JAVAC, "-encoding", "UTF-8", "-d", d / "tests",
            "src/Boards.java", "src/PreviewCache.java", "src/RecentBoards.java", "src/Navigation.java",
            "src/BoardTabs.java", "tests/BoardTabsTest.java",
            "tests/BoardsTest.java", "tests/CacheTest.java", "tests/NavigationTest.java")
        run(JAVA, "-cp", d / "tests", "ru.pmtools.holsttablet.BoardTabsTest")
        run(JAVA, "-cp", d / "tests", "ru.pmtools.holsttablet.BoardsTest")
        run(JAVA, "-cp", d / "tests", "ru.pmtools.holsttablet.CacheTest", d / "cache-test")
        run(JAVA, "-cp", d / "tests", "ru.pmtools.holsttablet.NavigationTest")
        run(AAPT, "compile", "--dir", "res", "-o", d / "res.zip")
        run(AAPT, "link", "-I", ANDROID, "--manifest", MANIFEST, "-A", "assets",
            "-o", d / "raw.apk", d / "res.zip")
        run(JAVAC, "-encoding", "UTF-8", "-source", "8", "-target", "8", "-Xlint:-options",
            "-classpath", ANDROID, "-d", d / "classes", *sorted((ROOT / "src").glob("*.java")))
        run(JAVA, "-cp", TOOLS / "lib/d8.jar", "com.android.tools.r8.D8", "--release",
            "--min-api", minimum, "--lib", ANDROID, "--output", d,
            *sorted((d / "classes").rglob("*.class")))
        with zipfile.ZipFile(d / "raw.apk", "a") as apk:
            apk.write(d / "classes.dex", "classes.dex", zipfile.ZIP_DEFLATED)
        run(ALIGN, "-p", "4", d / "raw.apk", d / "aligned.apk")
        if opts.check:
            return
        key, env = signing_environment(opts.init_key)
        result = d / "signed.apk"
        run(*SIGNER, "sign", "--ks", key, "--ks-key-alias", "holst",
            "--ks-pass", "env:HOLST_STORE", "--v4-signing-enabled", "false",
            "--out", result, d / "aligned.apk", env=env)
        run(*SIGNER, "verify", "--verbose", result)
        run(ALIGN, "-c", "4", result)
        with zipfile.ZipFile(result) as apk:
            if apk.testzip() or not {"AndroidManifest.xml", "resources.arsc", "classes.dex"} <= set(apk.namelist()):
                raise RuntimeError("Incomplete APK")
        output.parent.mkdir(exist_ok=True)
        with output.open("xb") as f:
            f.write(result.read_bytes())
        if output.read_bytes() != result.read_bytes():
            raise RuntimeError("Output copy differs")
        print(output, hashlib.sha256(output.read_bytes()).hexdigest())


if __name__ == "__main__":
    main()
