"""
Deterministic Synthetic Dataset Generator for DataMap: Privacy Release Gate.

Generates three fictional, synthetic college spreadsheets plus value-level ground_truth.json:
  1. synthetic_admissions.csv  (400 rows) — internal reference population
  2. synthetic_scholarships.csv (240 rows) — proposed release dataset
  3. synthetic_placements.csv   (120 rows) — auxiliary recipient dataset
  4. ground_truth.json                     — column-level & value-level ground truth

Every record is 100% fictional and synthetically generated using a fixed random seed.
"""

import csv
import json
import random
from pathlib import Path

SEED = 20261201

# Verhoeff tables (matches com.datamap.engine.checksum.VerhoeffChecksum)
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
    raise RuntimeError("Failed to compute Verhoeff digit")


def verhoeff_make_invalid(prefix_11: str) -> str:
    valid_d = int(verhoeff_make_valid(prefix_11)[-1])
    bad_d = (valid_d + 3) % 10
    cand = prefix_11 + str(bad_d)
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

DEPARTMENTS = ["CS", "EC", "ME", "CV", "IS"]
YEARS = ["22", "23", "24"]
CATEGORIES = ["GM", "OBC", "SC", "ST"]

SCHEMES_GENERAL = ["Merit Excellence Grant", "Need-Based Tuition Aid", "State Academic Bursary"]
SCHEMES_CATEGORY = {
    "SC": "SC/ST Post-Matric Scholarship",
    "ST": "SC/ST Post-Matric Scholarship",
    "OBC": "OBC Welfare Stipend",
}
COMPANIES = ["Apex Systems", "Beacon Analytics", "Crest Engineering", "Delta Circuits", "Vertex Cloud"]


def make_pan(rng: random.Random, last_name: str) -> str:
    # Standard synthetic PAN shape: [A-Z]{3}P[surname_initial][0-9]{4}[A-Z]
    letters = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    p1 = "".join(rng.choice(letters) for _ in range(3))
    entity = "P"
    p5 = last_name[0].upper()
    digits = f"{rng.randint(1000, 9999)}"
    last = rng.choice(letters)
    return f"{p1}{entity}{p5}{digits}{last}"


def generate():
    rng = random.Random(SEED)
    out_dir = Path(__file__).resolve().parent

    # Construct exact 400-row Replay profile in admissions:
    # Total = 400
    # ME total = 70 -> inside ME:
    #   year=24 total = 24 -> inside (ME, 24):
    #       Female total = 4 -> inside (ME, 24, Female):
    #           ST = 1, SC = 1, OBC = 1, GM = 1
    #       Male total = 20 -> non-ST/varied categories
    #   year=23/22 in ME = 46 rows
    # Non-ME departments (CS, EC, CV, IS) = 330 rows
    profiles = []

    # 1) ME + 24 + Female (4 rows, exactly 1 ST)
    for cat in ["ST", "SC", "OBC", "GM"]:
        profiles.append(("ME", "24", "Female", cat))

    # 2) ME + 24 + Male (20 rows)
    for i in range(20):
        cat = ["GM", "OBC", "SC", "GM", "OBC"][i % 5]
        profiles.append(("ME", "24", "Male", cat))

    # 3) ME + (22 or 23) (46 rows) -> total ME = 4 + 20 + 46 = 70
    for i in range(46):
        yr = "23" if i < 24 else "22"
        gen = "Female" if i % 2 == 0 else "Male"
        cat = ["GM", "OBC", "SC", "ST"][i % 4]
        profiles.append(("ME", yr, gen, cat))

    # 4) Remaining 330 rows across CS, EC, CV, IS
    other_depts = ["CS", "EC", "CV", "IS"]
    for i in range(330):
        dept = other_depts[i % 4]
        yr = YEARS[i % 3]
        gen = "Female" if i % 3 == 0 else "Male"
        cat = ["GM", "OBC", "SC", "ST"][i % 4]
        profiles.append((dept, yr, gen, cat))

    assert len(profiles) == 400
    rng.shuffle(profiles)

    # Track unique phones/emails/aadhaar-like/app-ids
    used_phones = set()
    used_aadhaar = set()
    used_app_ids = set()
    dept_yr_serial = {}

    def next_phone() -> str:
        while True:
            lead = rng.choice(["6", "7", "8", "9"])
            num = lead + "".join(str(rng.randint(0, 9)) for _ in range(9))
            if num not in used_phones:
                used_phones.add(num)
                return num

    def next_aadhaar_like() -> str:
        while True:
            lead = str(rng.randint(2, 9))
            p11 = lead + "".join(str(rng.randint(0, 9)) for _ in range(10))
            val = verhoeff_make_valid(p11)
            if val not in used_aadhaar:
                used_aadhaar.add(val)
                return f"{val[:4]}-{val[4:8]}-{val[8:]}"

    def next_bad_app_id() -> str:
        while True:
            lead = str(rng.randint(2, 9))
            p11 = lead + "".join(str(rng.randint(0, 9)) for _ in range(10))
            val = verhoeff_make_invalid(p11)
            if val not in used_app_ids:
                used_app_ids.add(val)
                return val

    admissions = []
    for idx, (dept, yr, gender, cat) in enumerate(profiles, start=1):
        key = (dept, yr)
        dept_yr_serial[key] = dept_yr_serial.get(key, 0) + 1
        serial = dept_yr_serial[key]
        usn = f"1VV{yr}{dept}{serial:03d}"

        fname = rng.choice(FIRST_NAMES_F if gender == "Female" else FIRST_NAMES_M)
        lname = rng.choice(LAST_NAMES)
        full_name = f"{fname} {lname}"
        dob_year = 2000 + int(yr) - 18
        dob = f"{dob_year}-{rng.randint(1, 12):02d}-{rng.randint(1, 28):02d}"
        mobile = next_phone()
        email = f"{fname.lower()}.{lname.lower()}{serial}@campus-example.edu"
        aadhaar_like = next_aadhaar_like()
        app_id = next_bad_app_id()

        admissions.append({
            "name": full_name,
            "USN": usn,
            "department": dept,
            "gender": gender,
            "DOB": dob,
            "category": cat,
            # Misleading header (R10): looks neutral, holds Aadhaar-like Verhoeff numbers
            "student_ref_code": aadhaar_like,
            "mobile": mobile,
            "email": email,
            # Negative trap (R9): 12 digits failing Verhoeff
            "application_id": app_id,
        })

    # Verify exact Replay counts on admissions
    f1 = [r for r in admissions if r["department"] == "ME"]
    f2 = [r for r in f1 if r["USN"][3:5] == "24"]
    f3 = [r for r in f2 if r["gender"] == "Female"]
    f4 = [r for r in f3 if r["category"] == "ST"]
    assert (len(admissions), len(f1), len(f2), len(f3), len(f4)) == (400, 70, 24, 4, 1), (
        f"Replay mismatch: {(len(admissions), len(f1), len(f2), len(f3), len(f4))}"
    )

    # Select 240 rows for scholarships (ensure the unique ME+24+Female+ST target is included,
    # plus a mix of large and small quasi-identifier groups < 5)
    target_row = f4[0]
    remaining = [r for r in admissions if r["USN"] != target_row["USN"]]
    rng.shuffle(remaining)
    schol_base = [target_row] + remaining[:239]
    rng.shuffle(schol_base)

    scholarships = []
    planted_remarks_values = []
    for row_num, adm in enumerate(schol_base, start=1):
        cat = adm["category"]
        # Plant category-revealing schemes on eligible rows (R7) + general schemes
        if cat in SCHEMES_CATEGORY and (row_num % 3 != 0):
            scheme = SCHEMES_CATEGORY[cat]
        else:
            scheme = rng.choice(SCHEMES_GENERAL)

        # Mix banded-friendly amounts + unique exact amounts (R4) + small groups < 5 (R5)
        if adm["USN"] == target_row["USN"]:
            exact_amount = 47850
        elif row_num <= 18:
            # Exact unique/rare amounts for R4/R5 testing
            exact_amount = 15000 + row_num * 375
        else:
            exact_amount = rng.choice([12000, 15000, 18000, 22000, 25000, 30000, 35000, 42000])

        acad_year = f"20{adm['USN'][3:5]}-{int(adm['USN'][3:5]) + 1:02d}"

        # Plant phone/email inside free-text remarks on 28 rows (R6)
        remark = "Verified for term disbursement"
        if row_num % 9 == 0:
            remark = f"Alternate contact shared by guardian: {adm['mobile']}"
            planted_remarks_values.append({
                "file": "synthetic_scholarships.csv",
                "row": row_num,
                "column": "remarks",
                "type": "PHONE",
                "value": adm["mobile"],
            })
        elif row_num % 13 == 0:
            remark = f"Follow up via {adm['email']} before disbursement"
            planted_remarks_values.append({
                "file": "synthetic_scholarships.csv",
                "row": row_num,
                "column": "remarks",
                "type": "EMAIL",
                "value": adm["email"],
            })
        elif row_num % 29 == 0:
            alt_phone = next_phone()
            remark = f"Call {alt_phone} or mail {adm['email']} for receipt"
            planted_remarks_values.append({
                "file": "synthetic_scholarships.csv",
                "row": row_num,
                "column": "remarks",
                "type": "PHONE",
                "value": alt_phone,
            })
            planted_remarks_values.append({
                "file": "synthetic_scholarships.csv",
                "row": row_num,
                "column": "remarks",
                "type": "EMAIL",
                "value": adm["email"],
            })

        scholarships.append({
            "USN": adm["USN"],
            "department": adm["department"],
            "scheme": scheme,
            "exact_amount": exact_amount,
            "academic_year": acad_year,
            "remarks": remark,
        })

    # Select 120 rows for placements from scholarships (100% USN overlap across all 3 files!)
    schol_by_usn = {r["USN"]: r for r in admissions}
    plac_base = schol_base[:120]
    # Ensure 96 of 120 contacts match admissions mobile (80% overlap), 24 are distinct mobiles
    placements = []
    for idx, adm in enumerate(plac_base, start=1):
        lname = adm["name"].split()[-1]
        contact = adm["mobile"] if idx <= 96 else next_phone()
        pan = make_pan(rng, lname)
        # Negative trap (R9): 10-digit exam seat number starting with 1-5 (not mobile)
        exam_seat = f"{rng.randint(1, 5)}{rng.randint(100000000, 999999999)}"
        # Negative trap: 10-character non-PAN code
        plac_code = f"PLMNT24{idx:03d}"

        placements.append({
            "USN": adm["USN"],
            "student_name": adm["name"],
            "department": adm["department"],
            "company": rng.choice(COMPANIES),
            "package_lpa": round(rng.uniform(4.2, 14.5), 2),
            "offer_date": f"2025-{rng.randint(1, 5):02d}-{rng.randint(10, 28):02d}",
            "contact_number": contact,
            "PAN": pan,
            "exam_seat_number": exam_seat,
            "placement_code": plac_code,
        })

    # Write CSV files
    def write_csv(filename: str, rows: list[dict]):
        path = out_dir / filename
        with path.open("w", newline="", encoding="utf-8") as f:
            writer = csv.DictWriter(f, fieldnames=list(rows[0].keys()))
            writer.writeheader()
            writer.writerows(rows)

    write_csv("synthetic_admissions.csv", admissions)
    write_csv("synthetic_scholarships.csv", scholarships)
    write_csv("synthetic_placements.csv", placements)

    # Compute ground truth USN clues
    usn_clues = []
    for fname, rows in [
        ("synthetic_admissions.csv", admissions),
        ("synthetic_scholarships.csv", scholarships),
        ("synthetic_placements.csv", placements),
    ]:
        for r_idx, row in enumerate(rows, start=1):
            usn = row["USN"]
            usn_clues.append({
                "file": fname,
                "row": r_idx,
                "column": "USN",
                "type": "USN_CLUE",
                "year": f"20{usn[3:5]}",
                "branch": usn[5:7],
            })

    # Verify mobile overlap math
    adm_mobiles = {r["mobile"] for r in admissions}
    plac_contacts = {r["contact_number"] for r in placements}
    overlap_contacts = len(adm_mobiles & plac_contacts)
    assert overlap_contacts == 96, f"Expected 96 overlap contacts, got {overlap_contacts}"

    ground_truth = {
        "synthetic": True,
        "seed": SEED,
        "disclaimer": "All records are fictional and synthetically generated for DataMap benchmark and demonstration.",
        "files": {
            "synthetic_admissions.csv": {"rows": len(admissions), "role": "reference_population", "released": False},
            "synthetic_scholarships.csv": {"rows": len(scholarships), "role": "proposed_release", "released": True},
            "synthetic_placements.csv": {"rows": len(placements), "role": "recipient_auxiliary", "released": False},
        },
        "column_level": {
            "positive_columns": [
                {"file": "synthetic_admissions.csv", "column": "student_ref_code", "type": "AADHAAR_LIKE", "scenario": "R10_misleading_header"},
                {"file": "synthetic_admissions.csv", "column": "mobile", "type": "PHONE"},
                {"file": "synthetic_admissions.csv", "column": "email", "type": "EMAIL"},
                {"file": "synthetic_placements.csv", "column": "contact_number", "type": "PHONE"},
                {"file": "synthetic_placements.csv", "column": "PAN", "type": "PAN", "scenario": "R8_structural_clue"},
                {"file": "synthetic_scholarships.csv", "column": "remarks", "type": "FREE_TEXT_PHONE_EMAIL", "scenario": "R6_free_text"},
                {"file": "all_three_files", "column": "USN", "type": "USN_CLUE", "scenario": "R1_and_usn_clue"},
            ],
            "negative_traps": [
                {"file": "synthetic_admissions.csv", "column": "application_id", "reason": "12_digits_fails_verhoeff", "scenario": "R9"},
                {"file": "synthetic_placements.csv", "column": "exam_seat_number", "reason": "10_digits_starts_1_to_5_not_mobile", "scenario": "R9"},
                {"file": "synthetic_placements.csv", "column": "placement_code", "reason": "10_chars_not_pan_shaped", "scenario": "R9"},
                {"file": "synthetic_scholarships.csv", "column": "exact_amount", "reason": "numeric_quasi_identifier_not_direct_pii", "scenario": "R4"},
            ],
        },
        "planted_linkage": {
            "usn_overlap_placements_to_scholarships": {"matched": 120, "denominator": 120, "coverage": 1.0},
            "usn_overlap_scholarships_to_admissions": {"matched": 240, "denominator": 240, "coverage": 1.0},
            "mobile_overlap_placements_to_admissions": {
                "matched": overlap_contacts,
                "denominator_placements": 120,
                "coverage_placements_to_admissions": 0.80,
                "denominator_admissions": 400,
                "coverage_admissions_to_placements": 0.24,
            },
        },
        "planted_replay_sequence": {
            "target_usn": target_row["USN"],
            "steps": [
                {"filter": "ALL", "count": 400},
                {"filter": "department=ME", "count": 70},
                {"filter": "year=2024", "count": 24},
                {"filter": "gender=Female", "count": 4},
                {"filter": "category=ST", "count": 1},
            ],
        },
        "value_level": {
            "remarks_hits": planted_remarks_values,
            "usn_clues_count": len(usn_clues),
            "usn_clues": usn_clues,
        },
    }

    gt_path = out_dir / "ground_truth.json"
    with gt_path.open("w", encoding="utf-8") as f:
        json.dump(ground_truth, f, indent=2)

    print(
        f"Generated 3 synthetic CSVs + ground_truth.json | "
        f"Replay: 400 -> {len(f1)} -> {len(f2)} -> {len(f3)} -> {len(f4)} | "
        f"Mobile overlap: {overlap_contacts}/120 (80%) | "
        f"Remarks hits: {len(planted_remarks_values)} | USN clues: {len(usn_clues)}"
    )


if __name__ == "__main__":
    generate()
