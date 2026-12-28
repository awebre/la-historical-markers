FROM mcr.microsoft.com/dotnet/aspnet:11.0 AS base
WORKDIR /app
ENV ASPNETCORE_HTTP_PORTS=80
EXPOSE 80
EXPOSE 443

FROM mcr.microsoft.com/dotnet/sdk:11.0 AS build
WORKDIR /src
COPY ["Web/LAHistoricalMarkers.Web.csproj", "Web/"]
COPY ["Core/LaHistoricalMarkers.Core.csproj", "Core/"]
RUN dotnet restore "Web/LAHistoricalMarkers.Web.csproj"
COPY . .
WORKDIR "/src/Web/"
RUN dotnet build "LAHistoricalMarkers.Web.csproj" -c Release -o /app/build

FROM build AS publish
RUN dotnet publish "LAHistoricalMarkers.Web.csproj" -c Release -o /app/publish

FROM base AS final
WORKDIR /app
COPY --from=publish /app/publish .
ENTRYPOINT ["dotnet", "LAHistoricalMarkers.Web.dll"]
