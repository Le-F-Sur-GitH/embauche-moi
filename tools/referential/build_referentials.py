# Rebuilds core/data/src/main/assets/referential/*.json from the official open data files.
#
# Sources (all under Licence Ouverte / Etalab):
#   INSEE NAF rev. 2   https://www.insee.fr/fr/statistiques/fichier/2120875/naf2008_liste_n1.xls
#                      .../naf2008_liste_n2.xls, .../naf2008_liste_n5.xls, .../naf2008_5_niveaux.xls
#   France Travail ROME https://www.data.gouv.fr/ (dataset "Répertoire Opérationnel des Métiers et des Emplois"),
#                      file "Arborescence principale" (xlsx)
#   geo.api.gouv.fr    https://geo.api.gouv.fr/regions and https://geo.api.gouv.fr/departements
#
# Usage: python3 build_referentials.py <dir with xlrd installed> <download dir> <output dir>
# The ROME file must be saved as rome_arbo.xlsx, the geo answers as regions.json / departements.json.
import sys, zipfile, json, re
sys.path.insert(0, sys.argv[1])
import xlrd
import xml.etree.ElementTree as ET
DL, OUT = sys.argv[2], sys.argv[3]

def clean(s):
    if isinstance(s, float) and s.is_integer():
        s = "%02d" % int(s)
    return re.sub(r"\s+", " ", str(s)).strip()

def rows(name):
    sh = xlrd.open_workbook(f"{DL}/{name}").sheet_by_index(0)
    return [[clean(c.value) for c in sh.row(r)] for r in range(sh.nrows)]

sections = [{"code": r[0], "label": r[1]} for r in rows("naf_n1.xls")[3:] if re.fullmatch(r"[A-U]", r[0])]
divisions_l = {r[0]: r[1] for r in rows("naf_n2.xls")[3:] if re.fullmatch(r"\d\d", r[0])}
sub_l = {r[0]: r[1] for r in rows("naf_n5.xls")[3:] if re.fullmatch(r"\d\d\.\d\d[A-Z]", r[0])}
hier = [r for r in rows("naf_5_niveaux.xls")[1:] if re.fullmatch(r"\d\d\.\d\d[A-Z]", r[0])]
div_section = {}
subclasses = []
for n5, n4, n3, n2, n1 in hier:
    div_section[n2] = n1
    subclasses.append({"code": n5, "label": sub_l[n5], "division": n2, "section": n1})
divisions = [{"code": c, "label": l, "section": div_section[c]} for c, l in sorted(divisions_l.items()) if c in div_section]
assert len(sections) == 21, len(sections)
assert len(divisions) == 88, len(divisions)
assert len(subclasses) == 732, len(subclasses)
json.dump({"source": "INSEE, NAF rév. 2 (2008), Licence Ouverte", "sections": sections, "divisions": divisions,
           "subclasses": subclasses}, open(f"{OUT}/naf_rev2.json", "w"), ensure_ascii=False, separators=(",", ":"))

z = zipfile.ZipFile(f"{DL}/rome_arbo.xlsx")
NS = "{http://schemas.openxmlformats.org/spreadsheetml/2006/main}"
ss = ["".join(t.text or "" for t in si.iter(NS + "t")) for si in ET.fromstring(z.read("xl/sharedStrings.xml")).iter(NS + "si")]
domains, fiches = [], {}
for row in ET.fromstring(z.read("xl/worksheets/sheet2.xml")).iter(NS + "row"):
    vals = {}
    for c in row.iter(NS + "c"):
        col = "".join(ch for ch in c.get("r") if ch.isalpha())
        v = c.find(NS + "v")
        vals[col] = (ss[int(v.text)] if c.get("t") == "s" else v.text) if v is not None else ""
    a, b, cc, d = (clean(vals.get(k, "")) for k in "ABCD")
    if not re.fullmatch(r"[A-N]", a) or not d:
        continue
    if not b:
        continue  # grand domaine
    if not cc:
        domains.append({"code": a + b, "label": d})
        continue
    code = a + b + cc
    if code not in fiches:
        fiches[code] = {"code": code, "label": d, "appellations": []}
    elif d != fiches[code]["label"] and d not in fiches[code]["appellations"]:
        fiches[code]["appellations"].append(d)
assert len(fiches) > 500, len(fiches)
json.dump({"source": "France Travail, ROME arborescence principale (octobre 2026), Licence Ouverte",
           "domains": domains, "fiches": list(fiches.values())},
          open(f"{OUT}/rome.json", "w"), ensure_ascii=False, separators=(",", ":"))

regions = sorted(({"code": r["code"], "label": r["nom"]} for r in json.load(open(f"{DL}/regions.json"))), key=lambda r: r["label"])
deps = [{"code": d["code"], "label": d["nom"], "region": d["codeRegion"]} for d in json.load(open(f"{DL}/departements.json"))]
assert len(regions) == 18 and len(deps) == 101, (len(regions), len(deps))
json.dump({"source": "geo.api.gouv.fr (COG INSEE), Licence Ouverte", "regions": regions, "departements": deps},
          open(f"{OUT}/geo.json", "w"), ensure_ascii=False, separators=(",", ":"))
print("sections", len(sections), "divisions", len(divisions), "subclasses", len(subclasses))
print("rome domains", len(domains), "fiches", len(fiches), "appellations", sum(len(f["appellations"]) for f in fiches.values()))
print("regions", len(regions), "departements", len(deps))
print(fiches.get("M1805"))
