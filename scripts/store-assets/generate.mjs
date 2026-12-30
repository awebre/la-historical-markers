// Run with Node, Chrome and ImageMagick. All inputs are local.
import { execFileSync } from 'node:child_process';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const root = fileURLToPath(new URL('../../store-assets/', import.meta.url));
const tmp = mkdtempSync(join(tmpdir(), 'lahm-store-'));
const chrome = process.env.CHROME || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome';
const raw = name => pathToFileURL(join(root, 'raw', name + '.png')).href;
const slides = [
  ['01-explore', 'Explore Louisiana', 'Discover roadside history<br>across the state.'],
  ['02-detail', 'Rich field guide', 'Read every plaque,<br>with one-tap directions.'],
  ['03-search', 'Statewide search', 'Find markers by place,<br>keyword, or sign type.'],
  ['04-field-log', 'Offline field log', 'Track places you’ve visited<br>and save stops for later.'],
  ['05-contribute', 'Community archive', 'Help document missing<br>markers along the way.'],
];
const play = 'google-play';
const apple = 'apple-app-store';
for (const dir of [apple, play]) mkdirSync(join(root, dir), { recursive: true });

function render(dir, name, width, height, body, css) {
  const page = join(tmp, 'index.html');
  const png = join(tmp, 'render.png');
  writeFileSync(page, `<!doctype html><meta charset="utf-8"><style>
    body{margin:0;background:#faf6f0;color:#24180f;overflow:hidden;text-align:center}
    header{font:700 2.5vw/1.2 -apple-system,BlinkMacSystemFont,sans-serif;
      text-transform:uppercase;letter-spacing:.17em;color:#9a7234}
    h1{font:700 6.65vw/1.09 'Iowan Old Style',Georgia,serif;letter-spacing:-.035em;
      margin:2.2vw 0 0;white-space:nowrap}
    .phone{position:absolute;left:50%;transform:translateX(-50%);background:#281c13;
      padding:1.45vw;border-radius:8.5vw;box-shadow:0 2vw 5vw #43281230,0 .4vw 1vw #24180f20,
      inset 0 0 0 2px #73563c}
    .phone img{width:100%;display:block;border-radius:7.1vw}
    ${css}</style>${body}`);
  execFileSync(chrome, ['--headless', '--no-first-run', '--disable-extensions',
    '--disable-background-networking', '--force-device-scale-factor=1',
    '--user-data-dir=' + join(tmp, 'profile'), '--window-size=' + width + ',' + height,
    '--screenshot=' + png, pathToFileURL(page).href], {stdio:'pipe'});
  const out = join(root, dir, name + '.png');
  execFileSync('magick', [png, '-alpha', 'off', '-strip', 'PNG24:' + out]);
  const size = execFileSync('magick', ['identify', '-format', '%wx%h', out]).toString();
  if (size !== width + 'x' + height) throw Error(out + ' rendered at ' + size);
  console.log(name, size);
}

try {
  execFileSync('magick', [join(root, 'raw/icon.png'), '-alpha', 'opaque', '-strip',
    'PNG32:' + join(root, play, 'app-icon-512.png')]);
  for (const ios of [true, false]) {
    for (const [name, kicker, title] of slides) {
      render(ios ? apple : play, name, ios ? 1320 : 1080, ios ? 2868 : 1920,
        `<header>${kicker}</header><h1>${title}</h1>
        <div class="phone"><img src="${raw((ios ? 'ios/' : 'android/') + name)}"></div>`,
        `header{margin-top:${ios ? 8 : 6}vw}
         header:before,header:after{content:'';display:inline-block;width:7vw;
           border-top:2px solid #d5bf9e;vertical-align:middle;margin:0 2vw}
         .phone{top:${ios ? 36 : 31}vw;width:${ios ? 84 : 66}vw}
         ${ios ? '' : '.phone{border-radius:5vw}.phone img{border-radius:3.6vw}'}
         h1{font-size:${name === '04-field-log' ? 6.35 : 6.65}vw}`);
    }
  }
  render(play, 'feature-graphic-1024x500', 1024, 500,
    `<img class="icon" src="${raw('icon')}"><header>Louisiana field guide</header>
     <h1>LA Historical Markers</h1><p>Explore Louisiana’s living roadside history.</p>
     <div class="phone"><img src="${raw('android/01-explore')}"></div>`,
    `body{text-align:left;padding:87px 0 0 74px}
     .icon{width:100px;border-radius:22px;box-shadow:0 5px 14px #43281224}
     header{margin-top:32px;font-size:14px}
     h1{margin-top:12px;font-size:49px;color:#432812}
     p{font:21px/1.4 -apple-system,sans-serif;color:#6e5c4c;margin-top:14px}
     .phone{left:78%;top:63px;width:302px;padding:8px;border-radius:23px}
     .phone img{border-radius:15px}
     body:after{content:'';display:block;width:469px;margin-top:32px;border-top:1px solid #e5d9c7}`);
} finally {
  rmSync(tmp, {recursive:true, force:true});
}
