"""Chạy trên CSDL kiểm thử mới đã nhập bluemoon.sql; cần requests, beautifulsoup4, openpyxl, pymupdf."""
import io,json,os,time,uuid,sys
from pathlib import Path
from datetime import date
import requests,openpyxl,pymupdf
from bs4 import BeautifulSoup
base=os.environ.get('TEST_URL','http://127.0.0.1:8080'); admin_pw=os.environ['TEST_ADMIN_PASSWORD']; cash_pw=os.environ['TEST_CASHIER_PASSWORD'];leader_pw=os.environ['TEST_LEADER_PASSWORD']; report=[]; out=Path(os.environ.get('TEST_RESULT','ket-qua-http.json')); run=uuid.uuid4().hex[:8];today=date.today().isoformat()
def case(id,desc,ok,observed):
 report.append({'mã':id,'nội dung':desc,'đạt':bool(ok),'quan sát':str(observed)});out.write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf8');print(id, 'OK' if ok else 'FAIL',flush=True);assert ok,(id,desc,observed)
def soup(r):return BeautifulSoup(r.text,'html.parser')
def csrf(r):return soup(r).select_one('input[name="_csrf"]')['value']
def get(s,path,params=None):return s.get(base+path,params=params,timeout=15)
def post(s,path,data,token):return s.post(base+path,data=dict(data,_csrf=token),timeout=20)
def login(name,pwd):
 s=requests.Session();r=post(s,'/login',dict(username=name,password=pwd),csrf(get(s,'/login')));assert r.url.endswith('/home') and r.status_code==200,(r.url,r.status_code);return s,csrf(r)
def rows(r):return [[c.get_text(strip=True) for c in tr.select('td')] for tr in soup(r).select('tbody tr')]
a,at=login('admin',admin_pw);c,ct=login('cash_demo',cash_pw);l,lt=login('lead_demo',leader_pw);case('HTTP-01','Ba vai trò đăng nhập và tới trang chính',True,'admin / cash_demo / lead_demo');case('HTTP-02','Tổ trưởng không được mở trang khoản thu',get(l,'/fees').status_code==403,'GET /fees');case('HTTP-03','Thiếu CSRF bị từ chối',a.post(base+'/rounds',timeout=10).status_code==403,'POST /rounds');payload=dict(fee=1,name='Dịch vụ '+run,period=run,starts=today,deadline=today);r=post(a,'/rounds',payload,at);case('HTTP-04','Mở đợt có tên vừa nhập',r.status_code==200 and payload['name'] in r.text,r.status_code);case('HTTP-05','Chặn trùng một khoản thu trong cùng kỳ',post(a,'/rounds',payload,at).status_code==400,'POST lặp');gift=dict(payload,fee=2,name='Quỹ '+run);assert post(a,'/rounds',gift,at).status_code==200
r=get(c,'/payments',{'household':1});pairs={tr.select_one('td').get_text(strip=True):tr.select_one('input')['name'] for tr in soup(r).select('tbody tr') if tr.select_one('input')};key=pairs[payload['name']];gkey=pairs[gift['name']];nonce=lambda:str(uuid.uuid4());
def pay(d,n=None):return post(c,'/payments',dict(household=1,method='CASH',nonce=n or nonce(),**d),ct)
def debt(s,view='debt',**extra):return rows(get(s,'/reports',dict(view=view,h='A101',**extra)))
def line():return next(x for x in debt(a) if payload['name'] in x)
case('HTTP-06','60 m² × 10.000 đồng/m²',line()[4:7]==['600000','0','600000'],line()[4:]);case('HTTP-07','Tự nguyện không tạo nợ',next(x for x in debt(a) if gift['name'] in x)[6]=='0','0 đồng');n=nonce();r=pay({key:200000,gkey:25000},n);loc=r.url.replace(base,'');case('HTTP-08','Thu gộp hai khoản, chỉ lập một biên lai',r.status_code==200 and '/receipts/' in loc and '225000' in r.text,loc);case('HTTP-09','Đóng một phần còn nợ đúng',line()[4:8]==['600000','200000','400000','Đóng một phần'],line()[4:]);case('HTTP-10','Gửi lại không nhân đôi',pay({key:200000},n).status_code==400 and line()[5]=='200000','Tổng đã nộp 200000');case('HTTP-11','Giao dịch vượt nợ bị từ chối',pay({key:400001,gkey:5000}).status_code==400 and line()[5]=='200000','HTTP 400, dư nợ không đổi');case('HTTP-12','In lại không thay đổi dữ liệu',get(c,loc).status_code==200 and line()[5]=='200000','GET biên lai A5');
r=get(c,'/reports',{'view':'cash','day':today});case('HTTP-13','Đối soát nhận được tiền từ quầy',r.status_code==200 and any(int(x[-1])>=225000 for x in rows(r)),rows(r));
case('HTTP-14','Thiếu lý do thì không được hủy',post(c,loc+'/void',dict(reason=''),ct).status_code==400,'HTTP 400');r=post(c,loc+'/void',dict(reason='Nhập nhầm theo ca kiểm thử'),ct);case('HTTP-15','Hủy giữ dấu vết và hoàn số dư',r.status_code==200 and 'ĐÃ HỦY' in r.text and line()[4:7]==['600000','0','600000'],line()[4:]);case('HTTP-16','Không hủy hai lần',post(c,loc+'/void',dict(reason='Hủy lần hai'),ct).status_code==400,'HTTP 400');
r=get(l,'/reports',dict(view='progress',area='Tổ 2'));case('HTTP-17','Phạm vi cố định theo tổ của tài khoản',r.status_code==200 and 'A101' in r.text and 'B202' not in r.text,'Tổ 1, không xuất hiện B202');case('HTTP-18','Tổ trưởng không xem đối soát',get(l,'/reports',{'view':'cash'}).status_code==403,'HTTP 403');
for v in ['history','progress','funds','gifts','population','cashdetail']:
 r=get(a,'/reports',{'view':v});case('VIEW-'+v,'Truy vấn '+v,r.status_code==200 and len(rows(r))>0,str(len(rows(r)))+' dòng');
for ext in ['xlsx','pdf']:
 r=get(l,'/reports/export/'+ext,{'view':'progress','area':'Tổ 2'});assert r.status_code==200,r.status_code
 if ext=='xlsx':text=' '.join(str(c) for row in openpyxl.load_workbook(io.BytesIO(r.content),read_only=True).active.values for c in row)
 else:
  with pymupdf.open(stream=r.content,filetype='pdf') as pdf:text=' '.join(p.get_text() for p in pdf)
 case('EXPORT-'+ext,'Mở và đọc file, đúng tổ', 'A101' in text and 'B202' not in text and 'Căn hộ' in text,str(len(r.content))+' byte');
