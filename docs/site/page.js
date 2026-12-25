const find = selector => document.querySelector(selector);
const themes = [...document.querySelectorAll('.themes button')];
const groups = [...document.querySelectorAll('.gallery')];
const tvVideo = find('#tv-video');
const overviewTab = find('[data-theme="overview"]');
const frameButton = find('#enlarge');
const slideControls = find('.controls');
const videoControls = find('.video-actions');
const videoButton = find('#toggle-video');
const soundButton = find('#toggle-sound');
let slides = [...find('.gallery:not([hidden])').children];
themes.forEach(theme => theme.onclick = () => {
  if (theme.getAttribute('aria-pressed') === 'true') return;
  themes.forEach(item => item.setAttribute('aria-pressed', item === theme));
  const watching = theme === overviewTab;
  tvVideo.hidden = !watching;
  frameButton.hidden = watching;
  slideControls.hidden = watching;
  videoControls.hidden = !watching;
  find('#overview').hidden = watching;
  if (watching) {
    if (!tvVideo.getAttribute('src')) tvVideo.src = 'media/okti-tv.mp4?v=20261225';
    tvVideo.play().catch(() => {});
    return;
  }
  tvVideo.pause();
  groups.forEach(group => group.hidden = group.dataset.group !== theme.dataset.theme);
  slides.forEach(slide => slide.setAttribute('aria-pressed', false));
  slides = [...find('.gallery:not([hidden])').children];
  showSlide(0);
});
let current = 0;

function showSlide(index) {
  current = (index + slides.length) % slides.length;
  const slide = slides[current];
  const image = slide.querySelector('img');
  slides.forEach(item => item.setAttribute('aria-pressed', item === slide));
  find('#screen').src = find('.light').src = image.src;
  find('#screen').alt = image.alt;
  find('#caption').textContent = slide.dataset.title || slide.textContent;
  find('#info').textContent = slide.dataset.info;
}
groups.forEach(group => [...group.children].forEach((slide, index) => slide.onclick = () => {
  showSlide(index);
  if (find('.tv').getBoundingClientRect().top < 0) find('.stage').scrollIntoView({block:'center'});
}));
find('.controls button:first-child').onclick = () => showSlide(current - 1);
find('.controls button:last-child').onclick = () => showSlide(current + 1);

find('#watch-overview').addEventListener('click', event => {
  if (event.ctrlKey || event.metaKey || event.shiftKey) return;
  event.preventDefault();
  overviewTab.click();
  overviewTab.focus();
});
videoButton.onclick = () => {
  if (tvVideo.paused) tvVideo.play().catch(() => {});
  else tvVideo.pause();
};
function updateVideoButton() {
  videoButton.textContent = tvVideo.paused ? 'Відтворити' : 'Пауза';
}
['play', 'pause', 'ended'].forEach(type => tvVideo.addEventListener(type, updateVideoButton));
soundButton.onclick = () => { tvVideo.muted = !tvVideo.muted; };
tvVideo.onvolumechange = () => {
  soundButton.textContent = tvVideo.muted ? 'Увімкнути звук' : 'Вимкнути звук';
};

const gallery = find('#gallery-dialog');
const galleryImage = gallery.querySelector('img');
const zoomImage = find('#zoom-image');
function updateGallery() {
  galleryImage.src = find('#screen').src;
  galleryImage.alt = find('#screen').alt;
  find('#gallery-caption').textContent = find('#caption').textContent;
  gallery.classList.remove('zoomed');
  zoomImage.setAttribute('aria-pressed', 'false');
  zoomImage.textContent = '+';
}
frameButton.onclick = () => {
  updateGallery();
  gallery.showModal();
};
find('[data-close]').onclick = () => gallery.close();
find('#gallery-prev').onclick = () => { showSlide(current - 1); updateGallery(); };
find('#gallery-next').onclick = () => { showSlide(current + 1); updateGallery(); };
zoomImage.onclick = () => {
  const zoomed = gallery.classList.toggle('zoomed');
  zoomImage.setAttribute('aria-pressed', String(zoomed));
  zoomImage.textContent = zoomed ? '−' : '+';
};
const compareSlider = find('.compare-control input');
function updateComparison() {
  find('.comparison').style.setProperty('--split', (100 - compareSlider.value) + '%');
}
compareSlider.oninput = updateComparison;
updateComparison();

const modal = find('#video-dialog');
const player = modal.querySelector('video');
document.querySelectorAll('[data-video]').forEach(link => {
  link.onclick = event => {
    if (!modal.showModal || event.ctrlKey || event.metaKey || event.shiftKey) return;
    event.preventDefault();
    find('#video-title').textContent = link.dataset.video;
    find('#fallback').href = player.src = link.href;
    const subs = find('#subs');
    subs.hidden = !link.href.includes('install-');
    if (!subs.hidden) subs.href = link.href.replace('.mp4', '.srt');
    if (!subs.hidden && location.protocol !== 'file:') {
      const track = document.createElement('track');
      track.kind = 'subtitles';
      track.label = 'Українська';
      track.srclang = 'uk';
      track.src = link.getAttribute('href').replace('media/', 'site/').replace('.mp4', '.vtt');
      player.append(track);
    }
    modal.showModal();
    player.play().catch(() => {}); // Native controls remain available if autoplay is blocked.
  };
});
modal.querySelector('button').onclick = () => modal.close();
modal.onclose = () => {
  player.pause();
  player.replaceChildren();
  player.removeAttribute('src');
  player.load();
};

const motto = find('.motto');
if (!matchMedia('(prefers-reduced-motion: reduce)').matches) {
  motto.innerHTML = motto.innerHTML.split('<br>').map(line =>
    line.split(' ').map(word => '<span>' + word + '</span>').join(' ')
  ).join('<br>');
}
const words = [...motto.querySelectorAll('span')];
const links = [...document.querySelectorAll('nav a')];
let pending = false;
function repaint() {
  pending = false;
  const progress = (innerHeight * .91 - motto.getBoundingClientRect().top) / (innerHeight * .32);
  words.forEach((word, i) => word.style.opacity = progress * words.length > i ? 1 : .32);
  const active = links.filter(link => find(link.hash).getBoundingClientRect().top < innerHeight * .4).pop();
  links.forEach(link => link === active ? link.setAttribute('aria-current','location') : link.removeAttribute('aria-current'));
}
function schedule() {
  if (!pending) requestAnimationFrame(repaint);
  pending = true;
}
addEventListener('scroll', schedule, {passive:true});
addEventListener('resize', schedule);
repaint();


function openHomeGuide() {
  if (location.hash === '#home') find('#home').open = true;
}
addEventListener('hashchange', openHomeGuide);
find('a[href="#home"]').addEventListener('click', () => find('#home').open = true);
openHomeGuide();
if (location.protocol === 'https:') {
  find('#site-address').textContent = ' (' + location.host + location.pathname + ')';
}

// Keep the instructions, download buttons and ADB command on the same release.
const releaseKey = 'okti.launcher.stable';
const releases = 'https://github.com/oktirus/OktiTVLauncher/releases';
const mirrorApk = 'https://oktitv.oktirus.site/download/OktiTV.apk';
const releaseVersions = [...document.querySelectorAll('[data-version]')];
const releaseFileNames = [...document.querySelectorAll('[data-filename]')];
const releaseDownloads = [...document.querySelectorAll('[data-apk]')];
function renderRelease({tag, name, size, notes}, mirrored = false) {
  if (!/^v\d+\.\d+\.\d+$/.test(tag) || !Number.isSafeInteger(size) || size <= 0) return false;
  const version = tag.slice(1);
  if (!['-debug', '-release', ''].some(suffix => name === `OktiTV-${version}${suffix}.apk`)) return false;
  releaseVersions.forEach(el => el.textContent = version);
  releaseFileNames.forEach(el => el.textContent = mirrored ? 'OktiTV.apk' : name);
  releaseDownloads.forEach(el => el.href = mirrored ? mirrorApk : `${releases}/download/${tag}/${name}`);
  find('#release').href = `${releases}/tag/${tag}`;
  find('#size').textContent = size < 1048576 ? Math.round(size / 1024) + ' КіБ'
    : (size / 1048576).toLocaleString('uk-UA', {maximumFractionDigits: 2}) + ' МіБ';
  if (typeof notes === 'string' && notes.trim()) find('#release-notes').textContent = notes;
  return true;
}

async function checkRelease() {
  // The mirror follows update.json and does not consume GitHub API requests.
  if (location.protocol !== 'file:') {
    const mirrorController = new AbortController();
    const mirrorTimer = setTimeout(() => mirrorController.abort(), 3000);
    try {
      const response = await fetch('https://oktirus.site/okti-release.json',
        {signal: mirrorController.signal, cache: 'no-cache'});
      if (response.ok) {
        const release = await response.json();
        const age = Date.now() / 1000 - release.checkedAt;
        if (age >= -300 && age < 3600 && renderRelease(release, true)) return;
      }
    } catch { /* Fall back to GitHub. */ }
    finally { clearTimeout(mirrorTimer); }
  }
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 6000);
  try {
    const response = await fetch('https://api.github.com/repos/oktirus/OktiTVLauncher/releases/latest',
      {signal: controller.signal, cache: 'no-cache'});
    if (!response.ok) throw new Error('Release unavailable');
    const data = await response.json();
    const apks = data.assets.filter(asset => asset.state === 'uploaded' && asset.name.endsWith('.apk'));
    if (data.draft || data.prerelease || apks.length !== 1) throw new Error('No unique stable APK');
    const release = {tag: data.tag_name, name: apks[0].name, size: apks[0].size, notes: data.body?.split('\n').filter(line => line.startsWith('- ')).slice(0,2).map(line => line.slice(2)).join(' ')};
    if (!renderRelease(release)) throw new Error('Unexpected release format');
    try { localStorage.setItem(releaseKey, JSON.stringify(release)); } catch { /* Storage is optional. */ }
  } catch {
    try {
      const cached = localStorage.getItem(releaseKey);
      if (cached) renderRelease(JSON.parse(cached));
    } catch { /* Keep bundled links. */ }
    find('#release-status').hidden = false;
  } finally {
    clearTimeout(timer);
  }
}
checkRelease();

if (location.origin === 'https://oktitv.oktirus.site' && navigator.globalPrivacyControl !== true && navigator.doNotTrack !== '1') {
  async function recordVisit() {
    if (document.visibilityState !== 'visible') return;
    document.removeEventListener('visibilitychange', recordVisit);
    const key = 'okti.visited';
    try {
      if (sessionStorage.getItem(key)) return;
    } catch { /* Storage may be disabled. */ }
    try {
      const response = await fetch('/metrics/visit', {
        headers: {'X-OktiTV-Visit': '1'}, mode: 'same-origin', credentials: 'omit', cache: 'no-store', keepalive: true
      });
      if (response.ok) sessionStorage.setItem(key, '1');
    } catch { /* Metrics never block the site. */ }
  }
  document.addEventListener('visibilitychange', recordVisit);
  recordVisit();
}

const copyPrompt = find('#copy-prompt');
copyPrompt.hidden = false;
copyPrompt.addEventListener('click', async () => {
  const prompt = find('#install-prompt');
  const result = find('#copy-result');
  try {
    await navigator.clipboard.writeText(prompt.textContent);
    result.textContent = 'Скопійовано. Встав промпт у вікно агента.';
  } catch {
    const selection = window.getSelection();
    selection.selectAllChildren(prompt);
    result.textContent = 'Текст виділено. Натисни Ctrl+C або ⌘C чи вибери «Копіювати».';
  }
});

const menuButton = find('.menu-button');
const nav = find('#site-nav');
menuButton.hidden = false;
function setMenu(open) {
  menuButton.setAttribute('aria-expanded', String(open));
  nav.classList.toggle('expanded', open);
  if (open) nav.querySelector('a').focus();
}
menuButton.onclick = () => setMenu(menuButton.getAttribute('aria-expanded') !== 'true');
nav.querySelectorAll('a').forEach(link => link.addEventListener('click', () => {
  if (menuButton.getBoundingClientRect().width) menuButton.focus({preventScroll:true});
  setMenu(false);
}));

const picker = find('#method-picker');
const wizard = find('#wizard');
const methods = [...document.querySelectorAll('.methods > details')];
const methodHints = ['Агент виконає команди', 'Потрібен пульт', 'Потрібна флешка', 'Передача через Wi-Fi', 'Команди для Windows'];
const confirmInstall = find('#confirm-install');
const themeStep = find('#theme-step');
const videoLinks = methods.map(method => method.querySelector('[data-video]'));
const methodSteps = methods.map((method, index) => {
  method.querySelector('summary').remove();
  const steps = [];
  let panel = document.createElement('div');
  const children = [...method.children];
  // The AI method has separate preparation, pairing and verification instructions.
  for (const child of children) {
    if (index === 0 && child.matches('h4') && !child.textContent.startsWith('На комп')) {
      steps.push(panel);
      panel = document.createElement('div');
    }
    panel.append(child);
  }
  steps.push(panel);
  return steps;
});
find('.methods').hidden = true;
confirmInstall.hidden = true;
themeStep.hidden = true;
picker.hidden = false;
const methodTitles = ['З ШІ на комп’ютері', 'З браузера на смарт ТВ', 'Через USB', 'З телефона Android', 'З комп’ютера через ADB'];
const methodButtons = methodTitles.map((title, index) => {
  const button = document.createElement('button');
  button.type = 'button';
  button.textContent = title;
  button.setAttribute('aria-pressed','false');
  const hint = document.createElement('small');
  hint.textContent = methodHints[index];
  button.append(hint);
  picker.append(button);
  button.onclick = () => selectMethod(index);
  return button;
});
wizard.innerHTML = '<section aria-labelledby="wizard-title"><p id="wizard-progress"></p><h4 id="wizard-title" tabindex="-1"></h4><div id="wizard-content"></div><div class="wizard-controls"><button type="button" id="wizard-back">Назад</button><button type="button" id="wizard-next">Далі</button></div></section>';
wizard.hidden = true;
let selectedMethod = 0;
let stepIndex = 0;
let steps = [];
const startNames = ['Підготуй комп’ютер', 'Відкрий APK у браузері телевізора', 'Відкрий APK із флешки', 'Надішли APK з телефона', 'Підключи телевізор і встанови APK'];

function selectMethod(index) {
  selectedMethod = index;
  methodButtons.forEach((button,i) => button.setAttribute('aria-pressed', String(i === index)));
  steps = methodSteps[index].map((element,i) => ({
    element, title: i === 0 ? startNames[index] : i === 1 ? 'Підготуй телевізор' : 'Запусти агента'
  }));
  if (index !== 0 && index !== 4) steps.push({element:confirmInstall, title:'Підтвердь встановлення'});
  steps.push({element:themeStep, title:'Вибери тему'});
  stepIndex = 0;
  showStep();
}
function showStep() {
  wizard.hidden = false;
  const step = steps[stepIndex];
  find('#wizard-progress').textContent = methodTitles[selectedMethod] + ' · Крок ' + (stepIndex + 1) + ' з ' + steps.length;
  const title = find('#wizard-title');
  title.textContent = step.title;
  find('#wizard-content').replaceChildren(step.element);
  step.element.hidden = false;
  const back = find('#wizard-back');
  const next = find('#wizard-next');
  back.textContent = stepIndex === 0 ? 'До способів' : 'Назад';
  next.textContent = stepIndex === steps.length - 1 ? 'Завершити' : 'Далі';
  title.focus({preventScroll:true});
  wizard.scrollIntoView({block:'start'});
}
function closeWizard() {
  wizard.hidden = true;
  methodButtons[selectedMethod].setAttribute('aria-pressed','false');
  methodButtons[selectedMethod].focus();
}
find('#wizard-back').onclick = () => {
  if (stepIndex === 0) closeWizard();
  else { stepIndex -= 1; showStep(); }
};
find('#wizard-next').onclick = () => {
  if (stepIndex === steps.length - 1) closeWizard();
  else { stepIndex += 1; showStep(); }
};
methods.forEach((method,index) => {
  const link = methodSteps[index][methodSteps[index].length - 1].querySelector('a[href="#choose-theme"]');
  link?.addEventListener('click', event => {
    event.preventDefault();
    stepIndex = steps.length - 1;
    showStep();
  });
  const video = videoLinks[index];
  if (video) video.classList.add('guide-video');
});

// Arrow keys move focus in the direction shown on a TV remote.
const directions = {ArrowLeft:[-1,0], ArrowRight:[1,0], ArrowUp:[0,-1], ArrowDown:[0,1]};
document.addEventListener('keydown', event => {
  const openDialog = find('dialog[open]');
  if (event.key === 'BrowserBack' || event.key === 'GoBack' || event.key === 'Escape') {
    if (openDialog) { event.preventDefault(); openDialog.close(); }
    else if (nav.classList.contains('expanded')) { event.preventDefault(); setMenu(false); menuButton.focus(); }
    else if (!wizard.hidden && wizard.contains(document.activeElement)) { event.preventDefault(); closeWizard(); }
    return;
  }
  const direction = directions[event.key];
  if (!direction || event.altKey || event.ctrlKey || event.metaKey) return;
  const from = document.activeElement;
  if (from.matches('textarea,select,video,[contenteditable]') ||
      (from.matches('input') && (from.type !== 'range' || direction[0]))) return;
  const candidates = [...(openDialog || document).querySelectorAll('a[href],button:not(:disabled),summary,input')].filter(element => {
    if (!element.getClientRects().length || element.tabIndex < 0) return false;
    const details = element.closest('details');
    return !details || details.open || element.matches('summary');
  });
  if (!candidates.length) return;
  const rect = from.getBoundingClientRect();
  const originX = rect.left + rect.width / 2;
  const originY = rect.top + rect.height / 2;
  let nearest;
  let distance = Infinity;
  for (const element of candidates) {
    if (element === from || element.matches('.skip')) continue;
    const box = element.getBoundingClientRect();
    const x = box.left + box.width / 2 - originX;
    const y = box.top + box.height / 2 - originY;
    const forward = x * direction[0] + y * direction[1];
    const sideways = Math.abs(x * direction[1] + y * direction[0]);
    const score = forward + sideways * 3;
    if (forward > 4 && score < distance) { nearest = element; distance = score; }
  }
  if (!nearest && from === document.body) nearest = candidates.find(el => !el.matches('.skip'));
  if (nearest) {
    const target = nearest.getBoundingClientRect();
    if (direction[1] && !openDialog && from !== document.body &&
        (target.top > innerHeight || target.bottom < 0)) return;
    event.preventDefault();
    nearest.focus({preventScroll:true});
    nearest.scrollIntoView({block:'nearest', inline:'nearest'});
  }
});
