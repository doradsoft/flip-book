"""Convert Android Gradle's debug JaCoCo report to repo-relative Codecov LCOV."""

from pathlib import Path
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parent
SOURCES = ROOT / "src/main/kotlin"
REPORT = ROOT / "build/reports/coverage/test/debug/report.xml"


def convert(report, sources):
    records = []
    covered = total = 0
    for package in report.findall("package"):
        for source in package.findall("sourcefile"):
            path = sources / package.attrib["name"] / source.attrib["name"]
            if not path.is_file():
                raise ValueError(f"Missing Android source: {path}")
            lines = source.findall("line")
            if not lines:
                continue
            # JaCoCo counts covered instructions, not execution frequency.
            coverage = [(int(line.attrib["nr"]), int(int(line.attrib["ci"]) > 0)) for line in lines]
            hits = sum(hit for _, hit in coverage)
            covered += hits
            total += len(lines)
            records.append(f"SF:kotlin/src/main/kotlin/{path.relative_to(sources).as_posix()}")
            records.extend(f"DA:{number},{hit}" for number, hit in coverage)
            records.extend([f"LF:{len(lines)}", f"LH:{hits}", "end_of_record"])

    # Check the entire report, including classes the JVM tests never loaded.
    counts = report.find("counter[@type='LINE']")
    if (not covered or counts is None or int(counts.attrib["covered"]) != covered
            or int(counts.attrib["missed"]) != total - covered):
        raise ValueError("Missing or inconsistent JaCoCo line coverage")
    return "\n".join(records) + "\n"


if __name__ == "__main__":
    (ROOT / "build/kotlin.lcov").write_text(
        convert(ElementTree.parse(REPORT).getroot(), SOURCES), encoding="utf-8"
    )
