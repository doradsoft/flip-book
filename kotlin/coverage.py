"""Convert Android Gradle's debug JaCoCo report to repo-relative Codecov LCOV."""

from pathlib import Path

from defusedxml import ElementTree

ROOT = Path(__file__).resolve().parent
SOURCES = ROOT / "src/main/kotlin"
REPORT = ROOT / "build/reports/coverage/test/debug/report.xml"


def source_files(report, sources):
    for package in report.findall("package"):
        for source in package.findall("sourcefile"):
            path = (sources / package.attrib["name"] / source.attrib["name"]).resolve()
            if not path.is_relative_to(sources) or not path.is_file():
                raise ValueError(f"Missing Android source: {path}")
            lines = source.findall("line")
            if lines:
                yield path.relative_to(sources).as_posix(), lines


def check_totals(report, covered, total):
    # Include classes the JVM tests never loaded.
    counts = report.find("counter[@type='LINE']")
    if not covered or counts is None:
        raise ValueError("Missing JaCoCo line coverage")
    if int(counts.attrib["covered"]) != covered or int(counts.attrib["missed"]) != total - covered:
        raise ValueError("Inconsistent JaCoCo line coverage")


def convert(report, sources):
    records = []
    covered = total = 0
    for path, lines in source_files(report, sources):
        records.append(f"SF:kotlin/src/main/kotlin/{path}")
        hits = 0
        for line in lines:
            # JaCoCo counts covered instructions, not execution frequency.
            hit = int(int(line.attrib["ci"]) > 0)
            hits += hit
            records.append(f"DA:{int(line.attrib['nr'])},{hit}")
        covered += hits
        total += len(lines)
        records.extend([f"LF:{len(lines)}", f"LH:{hits}", "end_of_record"])

    check_totals(report, covered, total)
    return "\n".join(records) + "\n"


if __name__ == "__main__":
    (ROOT / "build/kotlin.lcov").write_text(
        convert(ElementTree.parse(REPORT).getroot(), SOURCES), encoding="utf-8"
    )
