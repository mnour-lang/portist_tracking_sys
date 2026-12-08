/* تثبيت كتطبيق (PWA / تطبيق أندرويد TWA): تسجيل service worker على النطاق الحقيقي فقط */
try{if('serviceWorker' in navigator&&/^https:$/.test(location.protocol))addEventListener('load',()=>navigator.serviceWorker.register('/sw.js').catch(()=>{}))}catch(e){}
