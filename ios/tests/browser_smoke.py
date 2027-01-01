"""Optional local test: python -m pip install playwright; playwright install chromium."""
import os,pathlib
from playwright.sync_api import sync_playwright, expect
root=pathlib.Path(__file__).resolve().parents[1]
with sync_playwright() as p:
    opts={'headless':True}
    if os.getenv('CHROMIUM'):opts['executable_path']=os.environ['CHROMIUM']
    b=p.chromium.launch(**opts)
    page=b.new_page(viewport={'width':390,'height':844})
    page.add_init_script('window.SKY_DEMO=true')
    errors=[];remote=[]
    page.on('pageerror',lambda e: errors.append(str(e)))
    page.on('request',lambda q: remote.append(q.url) if q.url.startswith(('http:','https:')) else None)
    page.goto((root/'Generated/Sky/index.html').as_uri())
    expect(page.locator("#readout")).to_contain_text("field")
    assert 'Greenwich example' in page.locator('#status').inner_text()
    initial=page.locator('#readout').inner_text()
    page.mouse.move(155,330);page.mouse.down();page.mouse.move(235,355,steps=5);page.mouse.up()
    expect(page.locator("#readout")).not_to_have_text(initial)
    page.get_by_role('button',name='Search',exact=True).click()
    page.get_by_role('searchbox').fill('M31')
    page.locator('#content button').first.click()
    assert 'Andromeda' in page.locator('#title').inner_text()
    page.locator("img.photo").evaluate("i=>i.decode()")
    assert page.locator("img.photo").evaluate("i=>i.naturalWidth>0")
    page.get_by_role('button',name='Find in sky').click()
    expect(page.locator('#target')).to_contain_text('centred')
    page.get_by_role('button',name='Tonight',exact=True).click()
    assert 'astronomical dusk:' in page.locator('#content').inner_text()
    assert page.locator('#content button').count()>=3
    page.get_by_role('button',name='Close',exact=True).click()
    page.get_by_role('button',name='Display',exact=True).click()
    matched = page.get_by_role('button',name='Match my sky')
    expect(matched).to_contain_text('17.96 mag/arcsec')
    matched.click()
    assert 4 < float(page.get_by_label('Faintest star magnitude').input_value()) < 5
    value=page.evaluate("async()=>[await SkyLayers.brightness(89,0),await SkyLayers.brightness(51.4779,0)]")
    assert value[0] is None and abs(value[1]['sqm']-17.95856944)<1e-6
    page.get_by_label('Altitude grid').check()
    page.get_by_label('Red night mode').check()
    page.get_by_label('Latitude',exact=True).fill('-33.87')
    page.get_by_label('Longitude',exact=True).fill('151.21')
    page.get_by_role('button',name='Apply coordinates').click()
    assert 'Manual location' in page.locator('#content').inner_text()
    page.get_by_role('button',name='Close',exact=True).click()
    assert page.locator('body').evaluate("b=>b.classList.contains('night')")
    page.get_by_role('button',name='Search',exact=True).click()
    page.get_by_role('searchbox').fill('Jupiter')
    page.locator('#content button').first.click()
    assert page.get_by_text('Moon gallery',exact=True).is_visible()
    page.get_by_text('Europa',exact=True).first.click()
    assert 'next set' in page.locator('#content').inner_text()
    assert not errors,errors
    assert not remote,remote
    print("Offline chart: drag, search M31, credited photo, Find, Tonight, Bortle grid sampling, manual location, Jupiter gallery and red mode passed; no remote requests.")
    b.close()
