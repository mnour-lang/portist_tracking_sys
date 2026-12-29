#!/usr/bin/env bash
# تشغيل كل الاختبارات:  bash tests/run_all.sh
# المتطلبات: node, python3 + playwright (pip install playwright && playwright install chromium)
cd "$(dirname "$0")"; fail=0
echo "== build (المصادر ↔ الملف المبني)"; node ../tools/build.js --check || fail=1
echo "== server (Code.gs mock)"; node gstest.js | grep -E "FAIL" && fail=1
echo "== API Postgres (PGlite)"; node api.test.js | grep -E "FAIL" && fail=1
echo "== تنبيهات تطبيق أندرويد (Firebase)"; node fcm.test.js 2>/dev/null | grep -E "FAIL" && fail=1
for t in a7 a8 t13 t14 t17 t18 t19 t20 t21 t24 t25 t26 t27 t28 t29 t30 t31 t32 t33 t34 t35 t36 t37 t38 t39 t40 t41 t42 t43 t44 t45 t46; do echo "== $t"; python3 $t.py 2>&1 | tee /tmp/_t.log | grep -E "FAIL|Traceback|Error" && fail=1; done
node gsrv.js >/dev/null 2>&1 & S=$!; sleep 1
for t in e1 e2; do echo "== $t (cloud, two devices)"; python3 $t.py 2>&1 | tee /tmp/_t.log | grep -E "FAIL|Traceback|Error" && fail=1; pkill -f gsrv.js; node gsrv.js >/dev/null 2>&1 & S=$!; sleep 1; done
kill $S 2>/dev/null; pkill -f gsrv.js; sleep 1
dtest(){ # اختبار متصفح على خادم devserver جديد؛ يُعاد مرة واحدة فقط عند انهيار بنيوي (Traceback بلا FAIL صريح)
  for try in 1 2; do
    PORT=8790 APP_PASSWORD=k node devserver.js >/dev/null 2>&1 & D=$!
    for _i in $(seq 40); do curl -s -o /dev/null localhost:8790 && break; sleep 0.5; done; sleep 2
    echo "== $1"; python3 $2 > /tmp/_t.log 2>&1
    kill $D 2>/dev/null; wait $D 2>/dev/null; sleep 1
    if grep -q Traceback /tmp/_t.log && ! grep -q "^FAIL" /tmp/_t.log && [ $try = 1 ]; then echo "(إعادة المحاولة)"; continue; fi
    break
  done
  grep -E "FAIL|Traceback|Error" /tmp/_t.log && fail=1
}
dtest "e3 (Postgres, two browsers)" e3.py
dtest "t47 (photos)" t47.py
dtest "t48 (export stock)" t48.py
dtest "t49 (export stock in backup)" t49.py
dtest "t50 (save conflicts)" t50.py
dtest "t51 (customs codes)" t51.py
dtest "t52 (bill-to section + inline columns)" t52.py
dtest "t53 (invoice-only costs)" t53.py
dtest "t59 (warehouse photos, loading, share)" t59.py
dtest "t60 (in-page camera)" t60.py
echo "== t54 (invoice-consignment links)"; python3 t54.py 2>&1 | tee /tmp/_t.log | grep -E "FAIL|Traceback|Error" && fail=1
echo "== t55 (bank toggle on invoice page)"; python3 t55.py 2>&1 | tee /tmp/_t.log | grep -E "FAIL|Traceback|Error" && fail=1
echo "== t56 (mobile bottom nav)"; python3 t56.py 2>&1 | tee /tmp/_t.log | grep -E "FAIL|Traceback|Error" && fail=1
echo "== t57 (mobile invoice cards)"; python3 t57.py 2>&1 | tee /tmp/_t.log | grep -E "FAIL|Traceback|Error" && fail=1
echo "== t58 (warehouse)"; python3 t58.py 2>&1 | tee /tmp/_t.log | grep -E "FAIL|Traceback|Error" && fail=1
echo "== t61 (consignment whatsapp share)"; python3 t61.py 2>&1 | tee /tmp/_t.log | grep -E "FAIL|Traceback|Error" && fail=1
echo "== t62 (warehouse financials)"; python3 t62.py 2>&1 | tee /tmp/_t.log | grep -E "FAIL|Traceback|Error" && fail=1
echo "== t63 (delivery report financials)"; python3 t63.py 2>&1 | tee /tmp/_t.log | grep -E "FAIL|Traceback|Error" && fail=1
echo "== t64 (quotations)"; python3 t64.py 2>&1 | tee /tmp/_t.log | grep -E "FAIL|Traceback|Error" && fail=1
echo "== t65 (android TWA / PWA files)"; python3 t65.py 2>&1 | tee /tmp/_t.log | grep -E "FAIL|Traceback|Error" && fail=1
echo "== t66 (mobile polish)"; python3 t66.py 2>&1 | tee /tmp/_t.log | grep -E "FAIL|Traceback|Error" && fail=1
echo "== t67 (warehouse: add customer inline)"; python3 t67.py 2>&1 | tee /tmp/_t.log | grep -E "FAIL|Traceback|Error" && fail=1
echo "== t68 (customer codes + consignment codes)"; python3 t68.py 2>&1 | tee /tmp/_t.log | grep -E "FAIL|Traceback|Error" && fail=1
echo "== t73 (sender autofill + customer receivers)"; python3 t73.py 2>&1 | tee /tmp/_t.log | grep -E "FAIL|Traceback|Error" && fail=1
dtest "t72 (super admin)" t72.py
dtest "t74 (comments + tasks)" t74.py
dtest "t75 (chat + push)" t75.py
dtest "t76 (customer sync + todo collapse)" t76.py
dtest "t77 (kanban + drawer + palette)" t77.py
dtest "t78 (cash on delivery)" t78.py
dtest "t79 (invoice link + admin unlock)" t79.py
dtest "t80 (retry reads + show reason)" t80.py
dtest "t81 (financial settlement stage)" t81.py
dtest "t83 (delivery notices)" t83.py
dtest "t84 (documents)" t84.py
dtest "t85 (receipt: number, credit notes, phone in the footer)" t85.py
dtest "t86 (invoice: balance, print, shared file)" t86.py
dtest "t87 (invoice: fixed number, one save, offline)" t87.py
dtest "t71 (customer portal)" t71.py
dtest "t70 (reset wipes server + device)" t70.py
echo "== t82 (comma decimals)"; python3 t82.py 2>&1 | tee /tmp/_t.log | grep -E "FAIL|Traceback|Error" && fail=1
echo "== t69 (warehouse: save at the end, share only when saved)"; python3 t69.py 2>&1 | tee /tmp/_t.log | grep -E "FAIL|Traceback|Error" && fail=1
# لقطات الشاشة التي تولّدها بعض الاختبارات لا تُترك في المشروع
find .. -maxdepth 2 -type f \( -name "*.png" -o -name "*.jpg" \) -not -path "../node_modules/*" -delete 2>/dev/null
[ $fail = 0 ] && echo "ALL OK" || { echo "SOME FAILED"; exit 1; }
