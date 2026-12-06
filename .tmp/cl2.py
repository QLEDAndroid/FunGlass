p='CHANGELOG.md'
s=open(p,encoding='utf-8').read()
s=s.replace('## [Unreleased]\n## [Unreleased]\n','## [Unreleased]\n',1)
open(p,'w',encoding='utf-8').write(s)
print('ok')
