"""用已构建的 OPSLI JAR 独立编译可信的汽车或客户管理示例包，可输出隔离联调用的 JAR。"""

import argparse
import io
from pathlib import Path
import subprocess
import tempfile
from zipfile import ZipFile

CAR = "/gentest/carinfo/"
CUSTOMER = "/crm/customer/"
EXPECTED = {
    "TestCar.java", "TestCarMapper.java", "TestCarMapper.xml", "TestCarModel.java",
    "TestCarRestApi.java", "TestCarRestController.java", "ITestCarService.java",
    "TestCarServiceImpl.java",
}


CUSTOMER_FILES = {name.replace("TestCar", "BizCustomer") for name in EXPECTED}

DETAIL = {
    "TestMaintenance.java", "TestMaintenanceMapper.java", "TestMaintenanceMapper.xml",
    "TestMaintenanceModel.java", "TestMaintenanceRestController.java",
    "ITestMaintenanceService.java", "TestMaintenanceServiceImpl.java",
}


def prepare_libs(boot, lib, sample):
    replacements = {}
    for name in boot.namelist():
        if not name.startswith("BOOT-INF/lib/") or not name.endswith(".jar"):
            continue
        dest = lib / Path(name).name
        if not dest.name.startswith(("opsli-api-", "opsli-modulars-test-")):
            dest.write_bytes(boot.read(name))
            continue
        # 编译前剔除旧样例，缺文件或包路径错误不能从原 JAR 中补齐
        with ZipFile(io.BytesIO(boot.read(name))) as original, ZipFile(dest, "w") as clean:
            for entry in original.infolist():
                if sample not in entry.filename:
                    clean.writestr(entry, original.read(entry))
        replacements[name] = dest
    if len(replacements) != 2 or not list(lib.glob("java-sdk-*.jar")):
        raise ValueError("请提供包含 API、测试模块和又拍云 SDK 的 OPSLI 启动 JAR")
    return replacements


def compile_sample(archive, root, lib, sample):
    classes = root / "classes"
    sources = root / "src"
    classes.mkdir(parents=True)
    sources.mkdir()
    with ZipFile(archive) as download:
        entries = [n for n in download.namelist() if n.endswith((".java", ".xml"))]
        names = {Path(n).name for n in entries}
        expected = (CUSTOMER_FILES,) if sample == CUSTOMER else (EXPECTED, EXPECTED | DETAIL)
        if len(entries) != len(names) or names not in expected:
            raise ValueError(f"{archive} 后端文件与 {sample} 样例不符")
        if sample == CUSTOMER:
            for filename in ("index.tsx", "resource.ts"):
                suffix = "/src/views/modules" + sample + filename
                if sum(n.endswith(suffix) for n in download.namelist()) != 1:
                    raise ValueError(f"{archive} 请提供含 {filename} 的完整生成包")
        for entry in entries:
            if sample not in entry or ".." in Path(entry).parts:
                raise ValueError(f"非预期的样例路径 {entry}")
            if entry.endswith(".xml"):
                target = classes / ("org/opsli/modulars" + sample + "mapper/xml") / Path(entry).name
                target.parent.mkdir(parents=True, exist_ok=True)
            else:
                target = sources / Path(entry).name
            target.write_bytes(download.read(entry))
    subprocess.run([
        "javac", "--release", "25", "-encoding", "UTF-8", "-parameters", "-proc:full",
        "-processorpath", str(next(lib.glob("lombok-*.jar"))), "-classpath", str(lib / "*"),
        "-d", str(classes), *map(str, sources.glob("*.java")),
    ], check=True)
    print(f"{archive} 编译通过")
    return classes


def write_fixture(boot, replacements, classes, output, sample):
    for path in replacements.values():
        with ZipFile(path, "a") as module:
            for file in classes.rglob("*"):
                if not file.is_file():
                    continue
                name = file.relative_to(classes).as_posix()
                if sample not in name:
                    raise ValueError(f"非预期的编译路径 {name}")
                if name.startswith("org/opsli/api/") == path.name.startswith("opsli-api-"):
                    module.write(file, name)
    with ZipFile(output, "x") as result:
        for entry in boot.infolist():
            replacement = replacements.get(entry.filename)
            result.writestr(entry, replacement.read_bytes() if replacement else boot.read(entry))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("starter", type=Path)
    parser.add_argument("archives", nargs="+", type=Path)
    parser.add_argument("--sample", choices=("car", "customer"), default="car")
    parser.add_argument("--output", type=Path, help="用最后一个 ZIP 装入样例模块，仅用于隔离联调，文件须不存在")
    args = parser.parse_args()
    sample = CUSTOMER if args.sample == "customer" else CAR
    with tempfile.TemporaryDirectory() as tmp, ZipFile(args.starter) as boot:
        lib = Path(tmp) / "lib"
        lib.mkdir()
        replacements = prepare_libs(boot, lib, sample)
        for i, archive in enumerate(args.archives):
            classes = compile_sample(archive, Path(tmp) / str(i), lib, sample)
        if args.output:
            write_fixture(boot, replacements, classes, args.output, sample)


if __name__ == "__main__":
    main()
