FROM mcr.microsoft.com/dotnet/sdk:11.0 AS build
WORKDIR /src
COPY Migrator/ .
RUN dotnet publish -c Release -o /out -p:DebugType=None

FROM mcr.microsoft.com/dotnet/runtime:11.0-resolute-chiseled-extra
WORKDIR /app
COPY --from=build /out .
USER $APP_UID
ENTRYPOINT ["dotnet", "LAHistoricalMarkers.Migrator.dll"]
