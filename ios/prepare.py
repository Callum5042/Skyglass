#!/usr/bin/env python3
"""Build the iOS catalog from the Android source assets, never a second hand-edited copy."""
import base64, json, pathlib, shutil, sys
ROOT = pathlib.Path(__file__).resolve().parents[1]
SRC = ROOT / "app/src/main/assets"
def rows(name):
    return [s.split('|') for s in (SRC / (name+'.txt')).read_text().splitlines() if s.strip() and not s.startswith('#')]
def hours(s):
    a,b,c = map(float,s.lstrip('+-').split(':'))
    return (-1 if s.startswith('-') else 1)*(a+b/60+c/3600)
def catalog():
    names={int(hr):(name,desig) for hr,name,desig in rows('star_names')}
    stars=[]
    for line in (SRC/'bsc5.dat').read_text(encoding='ascii').splitlines():
        try:
            hr=int(line[:4]); ra=15*(int(line[75:77])+int(line[77:79])/60+float(line[79:83])/3600)
            dec=(-1 if line[83]=='-' else 1)*(int(line[84:86])+int(line[86:88])/60+int(line[88:90])/3600)
            mag=float(line[102:107])
        except (IndexError, ValueError): continue   # nova/nonstellar entries in BSC5
        n,d=names.get(hr,('',line[4:14].strip()))
        stars.append([hr,n,d,round(ra,6),round(dec,6),mag,line[109:114].strip(),float(line[148:154].strip() or 0),float(line[154:160].strip() or 0),float(line[161:166].strip() or 0),line[160:161],line[127:147].strip()])
    ds=[[ids.split(';')[0],name,ids+';'+aliases,k,round(hours(ra)*15,6),round(hours(dec),6),float(m) if m else None,con]
        for ids,name,aliases,k,ra,dec,m,major,minor,pa,con in rows('deep_sky')]
    figures=[[abbr,name,[list(map(int,seg.split('-'))) for seg in lines.split('/')]] for abbr,name,gen,lines in rows('constellations')]
    return dict(stars=stars,deep=ds,figures=figures,lore={r[0]:r[1:] for r in rows('constellation_lore')},
          facts={r[0]:r[1:] for r in rows('object_facts')},images={r[0]:r[1:] for r in rows('object_images')},showers=rows('meteor_showers'),art=rows('constellation_art'))
def prepare(dest):
    dest.mkdir(parents=True,exist_ok=True)
    shutil.copytree(ROOT/'ios/Web',dest,dirs_exist_ok=True)
    shutil.copytree(SRC/'object_images',dest/'object_images',dirs_exist_ok=True)
    shutil.copytree(SRC/'constellation_art',dest/'constellation_art',dirs_exist_ok=True)
    header,packed=(SRC/'light_pollution.bin').read_bytes().split(b'\n\n',1)
    grid=next(s for s in header.decode('ascii').splitlines() if s.startswith('grid ')).split()[1:]
    (dest/'light-map.js').write_text('window.SKY_MAP='+json.dumps(dict(grid=list(map(float,grid)),data=base64.b64encode(packed).decode('ascii')))+';\n')
    data=catalog()
    for _,v in data['images'].items():
        assert (dest/'object_images'/v[0]).is_file()
    (dest/'catalog.js').write_text('window.SKY_DATA='+json.dumps(data,ensure_ascii=True,separators=(',',':'))+';\n')
    print(f"Bundled {len(data['stars'])} stars, {len(data['deep'])} deep-sky objects and {len(data['figures'])} figures.")
if __name__=='__main__': prepare(pathlib.Path(sys.argv[1]) if len(sys.argv)>1 else ROOT/'ios/Generated/Sky')
