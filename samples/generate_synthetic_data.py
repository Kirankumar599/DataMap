"""
Deterministic Synthetic Dataset Generator for DataMap (API Contract v1.0 Section 12 Golden Fixtures).

Generates:
  - admissions.csv   (400 rows, 10 columns)
  - scholarships.csv (240 rows,  6 columns)
  - placements.csv   (120 rows, 10 columns)
  Total: 26 columns across 3 synthetic files.
  - ground_truth.csv  (26 rows: expected scan findings per column)
  - ground_truth.json (column-level, value-level, linkage, Replay T1 row_ref, and post-release targets)

All records are 100% fictional and synthetically generated with a fixed seed.
"""

import csv
import json
import random
from collections import Counter
from pathlib import Path

SEED = 20261201

_D = [
    [0, 1, 2, 3, 4, 5, 6, 7, 8, 9],
    [1, 2, 3, 4, 0, 6, 7, 8, 9, 5],
    [2, 3, 4, 0, 1, 7, 8, 9, 5, 6],
    [3, 4, 0, 1, 2, 8, 9, 5, 6, 7],
    [4, 0, 1, 2, 3, 9, 5, 6, 7, 8],
    [5, 9, 8, 7, 6, 0, 4, 3, 2, 1],
    [6, 5, 9, 8, 7, 1, 0, 4, 3, 2],
    [7, 6, 5, 9, 8, 2, 1, 0, 4, 3],
    [8, 7, 6, 5, 9, 3, 2, 1, 0, 4],
    [9, 8, 7, 6, 5, 4, 3, 2, 1, 0],
]
_P = [
    [0, 1, 2, 3, 4, 5, 6, 7, 8, 9],
    [1, 5, 7, 6, 2, 8, 3, 0, 9, 4],
    [5, 8, 0, 3, 7, 9, 6, 1, 4, 2],
    [8, 9, 1, 6, 0, 4, 3, 5, 2, 7],
    [9, 4, 5, 3, 1, 2, 6, 8, 7, 0],
    [4, 2, 8, 6, 5, 7, 3, 9, 0, 1],
    [2, 7, 9, 3, 8, 0, 6, 4, 1, 5],
    [7, 0, 4, 6, 9, 1, 3, 2, 5, 8],
]


def verhoeff_validate(num_str: str) -> bool:
    c = 0
    for i, ch in enumerate(reversed(num_str)):
        c = _D[c][_P[i % 8][int(ch)]]
    return c == 0


def verhoeff_make_valid(prefix_11: str) -> str:
    for d in range(10):
        cand = prefix_11 + str(d)
        if verhoeff_validate(cand):
            return cand
    raise RuntimeError("Failed to compute Verhoeff check digit")


def verhoeff_make_invalid(prefix_11: str) -> str:
    valid_d = int(verhoeff_make_valid(prefix_11)[-1])
    cand = prefix_11 + str((valid_d + 3) % 10)
    assert not verhoeff_validate(cand)
    return cand


FIRST_NAMES_F = [
    "Ananya", "Divya", "Kavya", "Meera", "Nandini", "Priya", "Roshni", "Sneha",
    "Tanvi", "Varsha", "Aishwarya", "Bhavana", "Chaitra", "Deepika", "Gowri", "Harshita",
]
FIRST_NAMES_M = [
    "Aarav", "Aditya", "Bharat", "Chetan", "Darshan", "Gaurav", "Harish", "Karthik",
    "Manoj", "Nikhil", "Pranav", "Rahul", "Rohan", "Siddharth", "Varun", "Vivek",
]
LAST_NAMES = [
    "Bhat", "Deshmukh", "Gowda", "Hegde", "Iyer", "Joshi", "Kulkarni", "Menon",
    "Murthy", "Naik", "Patil", "Prasad", "Rao", "Reddy", "Sharma", "Shetty", "Swamy",
]

SCHEMES_GENERAL = ["Merit Excellence Grant", "Need-Based Tuition Aid", "State Academic Bursary"]
COMPANIES = ["Apex Systems", "Beacon Analytics", "Crest Engineering", "Delta Circuits", "Vertex Cloud"]


def make_pan(rng: random.Random, last_name: str) -> str:
    letters = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    p1 = "".join(rng.choice(letters) for _ in range(3))
    p5 = last_name[0].upper()
    digits = f"{rng.randint(1000, 9999)}"
    last = rng.choice(letters)
    return f"{p1}P{p5}{digits}{last}"


def generate():
    rng = random.Random(SEED)
    out_dir = Path(__file__).resolve().parent

    # Exact 400-row Replay profile in admissions.csv:
    # Total = 400; ME = 70; (ME, batch=2024) = 24; (ME, 2024, F) = 4; (ME, 2024, F, ST) = 1 (T1)
    # Also include 6 BT students in admissions so scholarships.csv can have a 6-row BT cell (R5).
    profiles = []
    # ME + 2024 + F (4 rows, exactly 1 ST)
    for cat in ["ST", "SC", "OBC", "GM"]:
        profiles.append(("ME", "2024", "F", cat))
    # ME + 2024 + M (20 rows)
    for i in range(20):
        profiles.append(("ME", "2024", "M", ["GM", "OBC", "SC", "GM", "OBC"][i % 5]))
    # ME + 2022/2023 (46 rows) -> ME total = 70
    for i in range(46):
        yr = "2023" if i < 24 else "2022"
        gen = "F" if i % 2 == 0 else "M"
        cat = ["GM", "OBC", "SC", "ST"][i % 4]
        profiles.append(("ME", yr, gen, cat))
    # BT (6 rows, all batch 2023/2022) -> enables 6-row BT cell in scholarships.csv
    for i in range(6):
        profiles.append(("BT", "2023" if i < 3 else "2022", "F" if i % 2 == 0 else "M", ["GM", "OBC"][i % 2]))
    # Remaining 324 rows across CS, EC, CV, IS
    other_depts = ["CS", "EC", "CV", "IS"]
    for i in range(324):
        dept = other_depts[i % 4]
        yr = ["2022", "2023", "2024"][i % 3]
        gen = "F" if i % 3 == 0 else "M"
        cat = ["GM", "OBC", "SC", "ST"][i % 4]
        profiles.append((dept, yr, gen, cat))

    assert len(profiles) == 400
    rng.shuffle(profiles)

    used_phones = set()
    used_aadhaar = set()
    used_app_ids = set()
    dept_yr_serial = {}

    def next_phone() -> str:
        while True:
            num = rng.choice(["6", "7", "8", "9"]) + "".join(str(rng.randint(0, 9)) for _ in range(9))
            if num not in used_phones:
                used_phones.add(num)
                return num

    def next_aadhaar_like() -> str:
        while True:
            p11 = str(rng.randint(2, 9)) + "".join(str(rng.randint(0, 9)) for _ in range(10))
            val = verhoeff_make_valid(p11)
            if val not in used_aadhaar:
                used_aadhaar.add(val)
                return f"{val[:4]} {val[4:8]} {val[8:]}"

    def next_bad_app_id() -> str:
        while True:
            p11 = str(rng.randint(2, 9)) + "".join(str(rng.randint(0, 9)) for _ in range(10))
            val = verhoeff_make_invalid(p11)
            if val not in used_app_ids:
                used_app_ids.add(val)
                return val

    admissions = []
    t1_adm_index = None
    for idx, (dept, batch, gender, cat) in enumerate(profiles):
        yr2 = batch[2:]
        key = (dept, yr2)
        dept_yr_serial[key] = dept_yr_serial.get(key, 0) + 1
        serial = dept_yr_serial[key]
        usn = f"1VV{yr2}{dept}{serial:03d}"

        fname = rng.choice(FIRST_NAMES_F if gender == "F" else FIRST_NAMES_M)
        lname = rng.choice(LAST_NAMES)
        mobile = next_phone()
        email = f"{fname.lower()}.{lname.lower()}{serial}@campus-example.edu"

        admissions.append({
            "usn": usn,
            "student_name": f"{fname} {lname}",
            "department": dept,
            "batch": batch,
            "gender": gender,
            "category": cat,
            "ref_id": next_aadhaar_like(),
            "mobile": mobile,
            "email": email,
            "application_no": next_bad_app_id(),
        })
        if dept == "ME" and batch == "2024" and gender == "F" and cat == "ST":
            t1_adm_index = idx

    assert t1_adm_index is not None
    t1_usn = admissions[t1_adm_index]["usn"]
    t1_adm_row_ref = f"r_{t1_adm_index}"

    # Verify Replay on admissions.csv
    f1 = [r for r in admissions if r["department"] == "ME"]
    f2 = [r for r in f1 if r["batch"] == "2024"]
    f3 = [r for r in f2 if r["gender"] == "F"]
    f4 = [r for r in f3 if r["category"] == "ST"]
    assert (len(admissions), len(f1), len(f2), len(f3), len(f4)) == (400, 70, 24, 4, 1)

    # Build 240 rows for scholarships.csv:
    # - Include T1 (unique on department, scheme, amount_inr)
    # - Include all 6 BT students (so BT has size 6 for R5 small_group_limit = 10)
    # - Fill remaining 233 rows from other admissions rows (ensuring >= 23 unique rows on (department, scheme, amount_inr))
    bt_rows = [r for r in admissions if r["department"] == "BT"]
    t1_row = admissions[t1_adm_index]
    pool_rest = [r for r in admissions if r["department"] != "BT" and r["usn"] != t1_usn]
    rng.shuffle(pool_rest)
    schol_base = [t1_row] + bt_rows + pool_rest[:233]
    assert len(schol_base) == 240
    rng.shuffle(schol_base)

    # Exactly 8 phones and 3 emails in remarks across scholarships.csv (Section 12 golden fixture)
    remark_phone_indices = set(range(10, 90, 10))[:8] if False else {5, 19, 33, 47, 61, 75, 89, 103}
    remark_email_indices = {12, 54, 118}
    assert len(remark_phone_indices) == 8 and len(remark_email_indices) == 3

    scholarships = []
    planted_remarks = []
    t1_sch_row_ref = None
    for idx, adm in enumerate(schol_base):
        if adm["usn"] == t1_usn:
            t1_sch_row_ref = f"r_{idx}"

        cat = adm["category"]
        if adm["department"] == "BT":
            scheme = "Merit Excellence Grant"
            amount_inr = 25000
        elif cat in ("SC", "ST"):
            scheme = "SC/ST Post-Matric Scholarship"
            amount_inr = 47850 if adm["usn"] == t1_usn else (15000 + idx * 125 if idx < 30 else 22000)
        elif cat == "OBC":
            scheme = "OBC Welfare Stipend"
            amount_inr = 16000 + idx * 110 if idx < 30 else 18000
        else:
            scheme = "Merit Excellence Grant"
            amount_inr = 14000 + idx * 95 if idx < 30 else 20000

        yr2 = adm["batch"][2:]
        acad_year = f"{adm['batch']}-{int(yr2) + 1:02d}"

        remark = "Verified for term disbursement"
        if idx in remark_phone_indices:
            remark = f"Alternate contact shared by guardian: {adm['mobile']}"
            planted_remarks.append({"row_index": idx, "row_ref": f"r_{idx}", "type": "phone", "value": adm["mobile"]})
        elif idx in remark_email_indices:
            remark = f"Follow up via {adm['email']} before disbursement"
            planted_remarks.append({"row_index": idx, "row_ref": f"r_{idx}", "type": "email", "value": adm["email"]})

        scholarships.append({
            "usn": adm["usn"],
            "department": adm["department"],
            "scheme": scheme,
            "amount_inr": amount_inr,
            "academic_year": acad_year,
            "remarks": remark,
        })

    # Verify uniqueness & BT group count on scholarships
    dept_counts = Counter(r["department"] for r in scholarships)
    assert dept_counts["BT"] == 6
    qi_counts = Counter((r["department"], r["scheme"], r["amount_inr"]) for r in scholarships)
    unique_schol_rows = sum(1 for r in scholarships if qi_counts[(r["department"], r["scheme"], r["amount_inr"])] == 1)
    assert unique_schol_rows >= 20, f"Expected >=20 unique rows, got {unique_schol_rows}"
    assert qi_counts[(
        scholarships[int(t1_sch_row_ref.split("_")[1])]["department"],
        scholarships[int(t1_sch_row_ref.split("_")[1])]["scheme"],
        scholarships[int(t1_sch_row_ref.split("_")[1])]["amount_inr"],
    )] == 1

    # Select 120 rows for placements.csv from scholarships (100% USN overlap with f1 & f2)
    # 96 of 120 contact_no match admissions.mobile (0.80); 24 are distinct mobiles
    plac_base = schol_base[:120]
    placements = []
    for idx, adm in enumerate(plac_base):
        lname = adm["student_name"].split()[-1]
        contact_no = adm["mobile"] if idx < 96 else next_phone()
        pan_no = make_pan(rng, lname)
        exam_seat_no = f"{rng.randint(1, 5)}{rng.randint(100000000, 999999999)}"
        placement_code = f"PLMNT24{idx + 1:03d}"

        placements.append({
            "usn": adm["usn"],
            "student_name": adm["student_name"],
            "department": adm["department"],
            "company": rng.choice(COMPANIES),
            "package_lpa": round(rng.uniform(4.2, 14.5), 2),
            "offer_date": f"2025-{rng.randint(1, 5):02d}-{rng.randint(10, 28):02d}",
            "contact_no": contact_no,
            "pan_no": pan_no,
            "exam_seat_no": exam_seat_no,
            "placement_code": placement_code,
        })

    def write_csv(filename: str, rows: list[dict]):
        path = out_dir / filename
        with path.open("w", newline="", encoding="utf-8") as f:
            writer = csv.DictWriter(f, fieldnames=list(rows[0].keys()))
            writer.writeheader()
            writer.writerows(rows)

    write_csv("admissions.csv", admissions)
    write_csv("scholarships.csv", scholarships)
    write_csv("placements.csv", placements)

    # Canonical ground_truth.csv: 26 rows (one per column across f1, f2, f3)
    gt_columns = [
        # f1: admissions.csv (10 cols)
        ("f1", "admissions.csv", 1, "usn", "true", "roll_number", "high", "roll_number_encoding", "Direct + USN encoding"),
        ("f1", "admissions.csv", 2, "student_name", "true", "name", "low", "", "Header hint recommended"),
        ("f1", "admissions.csv", 3, "department", "false", "none", "", "", "Quasi-identifier"),
        ("f1", "admissions.csv", 4, "batch", "false", "none", "", "", "Quasi-identifier"),
        ("f1", "admissions.csv", 5, "gender", "false", "none", "", "", "Quasi-identifier"),
        ("f1", "admissions.csv", 6, "category", "false", "none", "", "", "Quasi-identifier"),
        ("f1", "admissions.csv", 7, "ref_id", "true", "aadhaar", "medium", "", "Misleading header + Verhoeff valid"),
        ("f1", "admissions.csv", 8, "mobile", "true", "phone", "high", "", "Direct identifier"),
        ("f1", "admissions.csv", 9, "email", "true", "email", "high", "", "Direct identifier"),
        ("f1", "admissions.csv", 10, "application_no", "false", "none", "", "", "Trap: 12 digits failing Verhoeff"),
        # f2: scholarships.csv (6 cols)
        ("f2", "scholarships.csv", 1, "usn", "true", "roll_number", "high", "roll_number_encoding", "Direct + join key + USN encoding"),
        ("f2", "scholarships.csv", 2, "department", "false", "none", "", "", "Quasi-identifier (includes 6-row BT cell)"),
        ("f2", "scholarships.csv", 3, "scheme", "false", "none", "", "implies_social_category", "Quasi-identifier + social category clue"),
        ("f2", "scholarships.csv", 4, "amount_inr", "false", "none", "", "", "Trap: numeric quasi-identifier"),
        ("f2", "scholarships.csv", 5, "academic_year", "false", "none", "", "", "Non-PII attribute"),
        ("f2", "scholarships.csv", 6, "remarks", "true", "free_text", "medium", "", "Free text with 8 phones and 3 emails"),
        # f3: placements.csv (10 cols)
        ("f3", "placements.csv", 1, "usn", "true", "roll_number", "high", "roll_number_encoding", "Direct + join key + USN encoding"),
        ("f3", "placements.csv", 2, "student_name", "true", "name", "low", "", "Header hint recommended"),
        ("f3", "placements.csv", 3, "department", "false", "none", "", "", "Non-PII attribute"),
        ("f3", "placements.csv", 4, "company", "false", "none", "", "", "Non-PII attribute"),
        ("f3", "placements.csv", 5, "package_lpa", "false", "none", "", "", "Non-PII attribute"),
        ("f3", "placements.csv", 6, "offer_date", "false", "none", "", "", "Non-PII attribute"),
        ("f3", "placements.csv", 7, "contact_no", "true", "phone", "high", "", "Direct identifier (96/120 match f1.mobile)"),
        ("f3", "placements.csv", 8, "pan_no", "true", "pan", "high", "pan_holder_and_initial", "Direct identifier + PAN structural clue"),
        ("f3", "placements.csv", 9, "exam_seat_no", "false", "none", "", "", "Trap: 10 digits failing mobile rule"),
        ("f3", "placements.csv", 10, "placement_code", "false", "none", "", "", "Trap: 10 chars not PAN-shaped"),
    ]
    assert len(gt_columns) == 26

    gt_csv_path = out_dir / "ground_truth.csv"
    with gt_csv_path.open("w", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        w.writerow(["file_id", "file_name", "ordinal", "column", "flagged", "label", "confidence", "clue_type", "notes"])
        w.writerows(gt_columns)

    adm_mobiles = {r["mobile"] for r in admissions}
    plac_contacts = {r["contact_no"] for r in placements}
    overlap_contacts = len(adm_mobiles & plac_contacts)
    assert overlap_contacts == 96

    ground_truth = {
        "synthetic": True,
        "seed": SEED,
        "disclaimer": "All records are fictional and synthetically generated for DataMap API Contract v1.0 Section 12 fixtures.",
        "files": {
            "admissions.csv": {"file_id": "f1", "rows": 400, "columns": 10},
            "scholarships.csv": {"file_id": "f2", "rows": 240, "columns": 6},
            "placements.csv": {"file_id": "f3", "rows": 120, "columns": 10},
        },
        "t1_target": {
            "usn": t1_usn,
            "admissions_row_ref": t1_adm_row_ref,
            "scholarships_row_ref": t1_sch_row_ref,
            "replay_facts": ["department", "batch", "gender", "category"],
            "expected_pool_sizes": [400, 70, 24, 4, 1],
        },
        "planted_linkage": {
            "usn_f2_to_f1": {"a_values": 240, "a_in_b": 240, "b_values": 400, "coverage_a_in_b": 1.0, "coverage_b_in_a": 0.6},
            "usn_f3_to_f1": {"a_values": 120, "a_in_b": 120, "b_values": 400, "coverage_a_in_b": 1.0, "coverage_b_in_a": 0.3},
            "contact_no_f3_to_mobile_f1": {"a_values": 120, "a_in_b": 96, "b_values": 400, "coverage_a_in_b": 0.8, "coverage_b_in_a": 0.24},
        },
        "scholarships_risk_metrics": {
            "unique_rows_on_dept_scheme_amount": unique_schol_rows,
            "bt_department_count": dept_counts["BT"],
        },
        "remarks_hits": planted_remarks,
    }
    with (out_dir / "ground_truth.json").open("w", encoding="utf-8") as f:
        json.dump(ground_truth, f, indent=2)

    print(
        f"Section 12 fixtures ready | 26 columns | "
        f"T1={t1_usn} (f1={t1_adm_row_ref}, f2={t1_sch_row_ref}) | "
        f"Replay: 400->70->24->4->1 | Mobile: {overlap_contacts}/120 (0.80) | "
        f"Remarks: 8 phones, 3 emails | Unique schol: {unique_schol_rows} | BT: {dept_counts['BT']}"
    )


if __name__ == "__main__":
    generate()
